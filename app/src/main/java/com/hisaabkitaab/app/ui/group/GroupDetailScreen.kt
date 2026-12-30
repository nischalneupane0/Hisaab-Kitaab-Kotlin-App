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
import com.hisaabkitaab.app.data.local.CachedGroupBundle
import com.hisaabkitaab.app.data.local.LocalCacheStore
import com.hisaabkitaab.app.data.model.*
import com.hisaabkitaab.app.data.remote.ApiClient
import com.hisaabkitaab.app.data.remote.GroupWebSocketClient
import com.hisaabkitaab.app.data.remote.WsConnectionState
import com.hisaabkitaab.app.push.HisaabPushManager
import com.hisaabkitaab.app.ui.components.LocalToastController
import com.hisaabkitaab.app.ui.components.ToastKind
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import com.hisaabkitaab.app.ui.components.*
import com.hisaabkitaab.app.ui.dashboard.compressCoverUri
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
private enum class TxDateFilterMode { ALL, TODAY, DAYS_7, DAYS_30, MONTHS_3, SPECIFIC_DATE }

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
    onBack: () -> Unit,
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
    var filterSpecificDate by remember(groupId) { mutableStateOf<LocalDate?>(null) }
    var filterDatePickerOpen by remember { mutableStateOf(false) }

    var expenseDialogOpen by remember { mutableStateOf(false) }
    var editingExpense by remember { mutableStateOf<ExpenseDto?>(null) }
    var selectedExpenseDetail by remember { mutableStateOf<ExpenseDto?>(null) }
    var expenseToDelete by remember { mutableStateOf<ExpenseDto?>(null) }
    var inviteDialogOpen by remember { mutableStateOf(false) }
    var settingsDialogOpen by remember { mutableStateOf(false) }
    var leaveGroupConfirmOpen by remember { mutableStateOf(false) }
    var leavingGroup by remember { mutableStateOf(false) }
    var deleteGroupConfirmOpen by remember { mutableStateOf(false) }
    var deletingGroup by remember { mutableStateOf(false) }
    var receiptSettlement by remember { mutableStateOf<SettlementDto?>(null) }
    var initialReceiptHandled by remember(groupId, initialReceiptId, focusNonce) { mutableStateOf(false) }
    var initialExpenseHandled by remember(groupId, initialExpenseId, focusNonce) { mutableStateOf(false) }
    var initialScrollHandled by remember(groupId, initialTab, focusNonce) { mutableStateOf(false) }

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
                    detail = newDetail
                    expenses = newExpenses
                    settlements = newSettlements
                    cacheStore.saveGroupBundle(
                        groupId,
                        CachedGroupBundle(newDetail, newExpenses, newSettlements),
                    )
                }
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
        if (isOnline) loadAll()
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
                            showMessage(nTitle, nBody, ToastKind.INFO)
                        }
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

    val coverPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            try {
                val bytes = compressCoverUri(context, uri)
                if (bytes != null) {
                    api.uploadGroupCover(groupId, bytes, "image/jpeg")
                    showMessage("Cover photo updated!", "Everyone in the group can now see it.")
                    loadAll()
                }
            } catch (e: Exception) {
                showMessage("Could not upload cover", e.message ?: "Please try again.", ToastKind.ERROR)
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
                            modifier = Modifier.size(HisaabSizes.iconButton),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            "Groups",
                            color = hk.inkPrimary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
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
        val coverUrl = api.resolveAssetUrl(group.coverUrl)

        val pendingForMe = remember(settlements, myMemberId) {
            settlements.filter { it.status == "PENDING" && it.toMemberId == myMemberId }
        }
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
                val loggedDate = NepaliDateConverter.formatDate(exp.createdAt, calendarSystem)
                val firstPayer = exp.payers.firstOrNull()
                val firstPayerMember = firstPayer?.let { memberMap[it.memberId] }
                val primaryPayerName = buildString {
                    append(firstPayerMember?.displayName ?: "?")
                    if (firstPayer?.memberId == myMemberId) append(" (You)")
                }
                val extraPayersCount = (exp.payers.size - 1).coerceAtLeast(0)
                val primaryPayerAmount = firstPayer?.let { CurrencyFormatter.format(it.amountPaid, currency) } ?: ""
                val splitTypeLabel = when (exp.splitType.uppercase()) {
                    "EQUAL" -> "Equal split"
                    "EXACT" -> "Exact amounts"
                    "PERCENT" -> "By %"
                    "SHARES" -> "By shares"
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
                    loggedDate = if (formattedDate != loggedDate) loggedDate else null,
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
                TxDateFilterMode.DAYS_30 -> !date.isBefore(thirtyDaysAgo) && !date.isAfter(todayDate)
                TxDateFilterMode.MONTHS_3 -> !date.isBefore(threeMonthsAgo) && !date.isAfter(todayDate)
                TxDateFilterMode.SPECIFIC_DATE -> filterSpecificDate?.let { date == it } ?: true
            }
        }

        val filteredExpenseCards = remember(expenseCards, dateFilterMode, filterSpecificDate, todayDate) {
            if (dateFilterMode == TxDateFilterMode.ALL) expenseCards
            else expenseCards.filter { matchesDateFilter(it.localDate) }
        }
        val filteredSettlements = remember(settlements, dateFilterMode, filterSpecificDate, todayDate) {
            if (dateFilterMode == TxDateFilterMode.ALL) settlements
            else settlements.filter { matchesDateFilter(NepaliDateConverter.toLocalDate(it.createdAt)) }
        }
        val activeFilterLabel = remember(dateFilterMode, filterSpecificDate, todayDate, calendarSystem) {
            when (dateFilterMode) {
                TxDateFilterMode.ALL -> null
                TxDateFilterMode.TODAY -> "Today (${NepaliDateConverter.formatLocalDate(todayDate, calendarSystem)})"
                TxDateFilterMode.DAYS_7 -> "Last 7 days"
                TxDateFilterMode.DAYS_30 -> "Last 30 days"
                TxDateFilterMode.MONTHS_3 -> "Last 3 months"
                TxDateFilterMode.SPECIFIC_DATE -> filterSpecificDate?.let {
                    NepaliDateConverter.formatLocalDate(it, calendarSystem)
                }
            }
        }

        val listState = rememberLazyListState()

        // Progressive pagination windows so long groups render instantaneously and scroll at locked 60/120fps
        var visibleExpensesCount by remember(groupId) { mutableIntStateOf(15) }
        var visibleSettlementsCount by remember(groupId) { mutableIntStateOf(15) }
        var visibleActivityCount by remember(groupId) { mutableIntStateOf(20) }

        // Reset tab page windows cleanly when switching tabs or date filters
        LaunchedEffect(selectedTab, groupId, dateFilterMode, filterSpecificDate) {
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
        LaunchedEffect(detail != null, initialTab, focusNonce, pendingForMe.isNotEmpty(), displayedTransfers.size) {
            if (detail != null && !initialScrollHandled && !initialTab.isNullOrBlank()) {
                initialScrollHandled = true
                delay(180L)
                val planIndex = if (pendingForMe.isNotEmpty()) 2 else 1
                val tabsIndex = planIndex + 1 + displayedTransfers.size
                val targetIndex = when (initialTab.lowercase()) {
                    "plan" -> planIndex
                    "expenses", "members", "settlements", "activity" -> tabsIndex
                    else -> 0
                }
                if (targetIndex > 0) {
                    runCatching { listState.animateScrollToItem(targetIndex) }
                }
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
                                    .size(1080, 560)
                                    .crossfade(false)
                                    .build()
                            }
                            AsyncImage(
                                model = coverReq,
                                contentDescription = "${group.name} cover",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(188.dp)
                                    .background(hk.cardAlt),
                            )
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
                                    onClick = {
                                        if (requireOnline("edit group settings or cover photo")) {
                                            settingsDialogOpen = true
                                        }
                                    },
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
                                    Button(
                                        onClick = {
                                            if (requireOnline("settle up")) {
                                                settleOneGoFlag = false
                                                settleDialogState = Triple(myMemberId, topCreditorId, -myBalance)
                                            }
                                        },
                                        colors = ButtonDefaults.buttonColors(containerColor = hk.settled, contentColor = Color.White),
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier.weight(1f),
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                                    ) {
                                        Text("Settle Up", fontSize = 13.sp, fontWeight = FontWeight.Bold)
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
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text("Your net balance:", fontSize = 13.sp, color = hk.inkSecondary)
                                Text(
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
                    if (myBalance < 0L && topCreditorId != null) {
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
                                    "Clear ${CurrencyFormatter.format(-myBalance, currency)} in 1 transfer",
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
                                    val target = if (oneGoMode && oneGoPlan.collectorMemberId != null && oneGoPlan.collectorMemberId != myMemberId) {
                                        oneGoPlan.collectorMemberId
                                    } else topCreditorId
                                    settleOneGoFlag = true
                                    settleDialogState = Triple(myMemberId, target, -myBalance)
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
                    TransferRowCard(
                        transfer = t,
                        fromMember = fromM,
                        toMember = toM,
                        currency = currency,
                        isReceiver = isReceiver,
                        canAct = isSender || isReceiver || isAdminShadow,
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
                                .padding(vertical = 8.dp),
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
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            listOf(
                                TxDateFilterMode.ALL to "All",
                                TxDateFilterMode.TODAY to "Today",
                                TxDateFilterMode.DAYS_7 to "7d",
                                TxDateFilterMode.DAYS_30 to "30d",
                                TxDateFilterMode.MONTHS_3 to "3 Months",
                            ).forEach { (mode, label) ->
                                val active = dateFilterMode == mode
                                Text(
                                    text = label,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (active) Color.White else hk.inkPrimary,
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
                                            if (mode != TxDateFilterMode.SPECIFIC_DATE) {
                                                filterSpecificDate = null
                                            }
                                        }
                                        .padding(horizontal = 10.dp, vertical = 6.dp),
                                )
                            }

                            // Pick specific date button (bounded to last 3 months up to today)
                            val dateActive = dateFilterMode == TxDateFilterMode.SPECIFIC_DATE && filterSpecificDate != null
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (dateActive) hk.crimsonSoft else hk.cardAlt)
                                    .border(
                                        1.dp,
                                        if (dateActive) hk.crimson else hk.border.copy(alpha = 0.7f),
                                        RoundedCornerShape(10.dp),
                                    )
                                    .clickable { filterDatePickerOpen = true }
                                    .padding(horizontal = 10.dp, vertical = 6.dp),
                            ) {
                                Icon(
                                    Icons.Rounded.CalendarMonth,
                                    contentDescription = "Pick filter date",
                                    tint = if (dateActive) hk.crimsonText else hk.inkSecondary,
                                    modifier = Modifier.size(14.dp),
                                )
                                Text(
                                    text = if (dateActive) {
                                        NepaliDateConverter.formatLocalDate(filterSpecificDate!!, calendarSystem)
                                    } else {
                                        "Pick Date"
                                    },
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (dateActive) hk.crimsonText else hk.inkPrimary,
                                )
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
                                            filterSpecificDate = null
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
                                if (activeFilterLabel != null) {
                                    Button(
                                        onClick = {
                                            dateFilterMode = TxDateFilterMode.ALL
                                            filterSpecificDate = null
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
                                if (activeFilterLabel != null) {
                                    Button(
                                        onClick = {
                                            dateFilterMode = TxDateFilterMode.ALL
                                            filterSpecificDate = null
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
                onDismissRequest = { expenseToDelete = null },
                containerColor = hk.card,
                title = { Text("Delete expense?", fontWeight = FontWeight.Bold, color = hk.inkPrimary) },
                text = {
                    Text(
                        "Delete \"${toDelete.title}\" (${CurrencyFormatter.format(toDelete.totalAmount, currency)})? Balances will recalculate automatically.",
                        color = hk.inkSecondary,
                        fontSize = 13.sp,
                    )
                },
                confirmButton = {
                    Button(
                        colors = ButtonDefaults.buttonColors(containerColor = hk.crimson, contentColor = Color.White),
                        onClick = {
                            scope.launch {
                                try {
                                    api.deleteExpense(groupId, toDelete.id)
                                    expenseToDelete = null
                                    showMessage("Expense deleted", "\"${toDelete.title}\" removed and balances updated.", ToastKind.INFO)
                                    loadAll()
                                } catch (e: Exception) {
                                    showMessage("Delete failed", e.message ?: "Please try again.", ToastKind.ERROR)
                                }
                            }
                        },
                    ) { Text("Delete", fontWeight = FontWeight.Bold) }
                },
                dismissButton = {
                    TextButton(onClick = { expenseToDelete = null }) {
                        Text("Cancel", color = hk.inkSecondary, fontWeight = FontWeight.SemiBold)
                    }
                },
            )
        }

        if (settingsDialogOpen) {
            var editName by remember(group.name) { mutableStateOf(group.name) }
            var editDesc by remember(group.description) { mutableStateOf(group.description) }
            var editAuto by remember(group.autoConfirmSettlements) { mutableStateOf(group.autoConfirmSettlements) }
            var saving by remember { mutableStateOf(false) }
            var removingCover by remember { mutableStateOf(false) }

            AlertDialog(
                onDismissRequest = { if (!saving && !removingCover) settingsDialogOpen = false },
                containerColor = hk.card,
                title = { Text("Group Settings", fontWeight = FontWeight.Bold, color = hk.inkPrimary) },
                text = {
                    Column(
                        modifier = Modifier.verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        // Cover Photo controls inside Settings popup
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Cover Photo", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = hk.inkSecondary)
                            if (!coverUrl.isNullOrBlank()) {
                                AsyncImage(
                                    model = coverUrl,
                                    contentDescription = "Current cover",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(92.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .border(1.dp, hk.border, RoundedCornerShape(12.dp)),
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                OutlinedButton(
                                    onClick = {
                                        settingsDialogOpen = false
                                        coverPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                                    },
                                    enabled = !saving && !removingCover,
                                    shape = RoundedCornerShape(10.dp),
                                    border = BorderStroke(1.dp, hk.border),
                                    colors = ButtonDefaults.outlinedButtonColors(
                                        containerColor = hk.cardAlt,
                                        contentColor = hk.inkPrimary,
                                    ),
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Icon(Icons.Rounded.PhotoCamera, null, tint = hk.crimsonText, modifier = Modifier.size(HisaabSizes.iconInline))
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        if (coverUrl.isNullOrBlank()) "Add Cover" else "Change Cover",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = hk.inkPrimary,
                                    )
                                }
                                if (!coverUrl.isNullOrBlank()) {
                                    OutlinedButton(
                                        onClick = {
                                            removingCover = true
                                            scope.launch {
                                                try {
                                                    api.deleteGroupCover(groupId)
                                                    settingsDialogOpen = false
                                                    showMessage("Cover photo removed", kind = ToastKind.INFO)
                                                    loadAll()
                                                } catch (e: Exception) {
                                                    showMessage("Could not remove cover", e.message ?: "Please try again.", ToastKind.ERROR)
                                                } finally {
                                                    removingCover = false
                                                }
                                            }
                                        },
                                        enabled = !saving && !removingCover,
                                        shape = RoundedCornerShape(10.dp),
                                        border = BorderStroke(1.dp, hk.crimson.copy(alpha = 0.6f)),
                                        colors = ButtonDefaults.outlinedButtonColors(
                                            containerColor = hk.crimsonSoft,
                                            contentColor = hk.crimsonText,
                                        ),
                                    ) {
                                        Text(
                                            if (removingCover) "..." else "Remove",
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = hk.crimsonText,
                                        )
                                    }
                                }
                            }
                        }

                        if (myRole == "ADMIN") {
                            HorizontalDivider(color = hk.border.copy(alpha = 0.5f))
                            OutlinedTextField(
                                value = editName,
                                onValueChange = { editName = it },
                                label = { Text("Group Name") },
                                singleLine = true,
                            )
                            OutlinedTextField(
                                value = editDesc,
                                onValueChange = { editDesc = it },
                                label = { Text("Description") },
                                singleLine = true,
                            )
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Switch(checked = editAuto, onCheckedChange = { editAuto = it })
                                Spacer(Modifier.width(10.dp))
                                Text("Auto-confirm settlements", fontSize = 13.sp, color = hk.inkPrimary)
                            }
                        }

                        HorizontalDivider(color = hk.border.copy(alpha = 0.5f))

                        // Leave Group (any member) & Delete Group (Admin only) — enabled only when all transactions are settled
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(hk.crimsonSoft.copy(alpha = 0.7f))
                                .border(1.dp, hk.crimson.copy(alpha = 0.35f), RoundedCornerShape(14.dp))
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "Group Membership",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = hk.crimsonText,
                                )
                                Text(
                                    text = if (allTransactionsSettled) "All settled" else "Unsettled",
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (allTransactionsSettled) hk.settledText else hk.brassText,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(if (allTransactionsSettled) hk.settledSoft else hk.brassSoft)
                                        .padding(horizontal = 8.dp, vertical = 2.dp),
                                )
                            }
                            if (!allTransactionsSettled) {
                                Text(
                                    text = "Settle all balances and confirm any pending payments before leaving or deleting this group.",
                                    fontSize = 11.sp,
                                    lineHeight = 15.sp,
                                    color = hk.inkSecondary,
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                OutlinedButton(
                                    enabled = allTransactionsSettled && !saving && !removingCover && !leavingGroup && !deletingGroup,
                                    onClick = {
                                        if (requireOnline("leave this group")) {
                                            leaveGroupConfirmOpen = true
                                        }
                                    },
                                    shape = RoundedCornerShape(10.dp),
                                    border = BorderStroke(
                                        1.dp,
                                        if (allTransactionsSettled) hk.crimson.copy(alpha = 0.65f) else hk.border.copy(alpha = 0.5f),
                                    ),
                                    colors = ButtonDefaults.outlinedButtonColors(
                                        containerColor = hk.card,
                                        contentColor = hk.crimsonText,
                                        disabledContainerColor = hk.cardAlt,
                                        disabledContentColor = hk.inkMuted,
                                    ),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Icon(
                                        Icons.AutoMirrored.Rounded.Logout,
                                        contentDescription = null,
                                        modifier = Modifier.size(15.dp),
                                    )
                                    Spacer(Modifier.width(5.dp))
                                    Text("Leave", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                }
                                if (myRole == "ADMIN") {
                                    Button(
                                        enabled = allTransactionsSettled && !saving && !removingCover && !leavingGroup && !deletingGroup,
                                        onClick = {
                                            if (requireOnline("delete this group")) {
                                                deleteGroupConfirmOpen = true
                                            }
                                        },
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = hk.crimson,
                                            contentColor = Color.White,
                                            disabledContainerColor = hk.border.copy(alpha = 0.45f),
                                            disabledContentColor = hk.inkMuted,
                                        ),
                                        shape = RoundedCornerShape(10.dp),
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                                        modifier = Modifier.weight(1f),
                                    ) {
                                        Icon(
                                            Icons.Rounded.Delete,
                                            contentDescription = null,
                                            modifier = Modifier.size(15.dp),
                                        )
                                        Spacer(Modifier.width(5.dp))
                                        Text("Delete", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
                    }
                },
                confirmButton = {
                    if (myRole == "ADMIN") {
                        Button(
                            enabled = !saving && !removingCover && editName.isNotBlank(),
                            colors = ButtonDefaults.buttonColors(containerColor = hk.crimson, contentColor = Color.White),
                            onClick = {
                                saving = true
                                scope.launch {
                                    try {
                                        api.updateGroup(groupId, editName.trim(), editDesc.trim(), editAuto)
                                        settingsDialogOpen = false
                                        showMessage("Group settings saved", "Changes are live for everyone.")
                                        loadAll()
                                    } catch (e: Exception) {
                                        showMessage("Failed to update", e.message ?: "Please try again.", ToastKind.ERROR)
                                    } finally {
                                        saving = false
                                    }
                                }
                            },
                        ) { Text(if (saving) "Saving..." else "Save", fontWeight = FontWeight.Bold) }
                    } else {
                        TextButton(onClick = { settingsDialogOpen = false }) {
                            Text("Done", color = hk.inkPrimary, fontWeight = FontWeight.Bold)
                        }
                    }
                },
                dismissButton = {
                    if (myRole == "ADMIN") {
                        TextButton(enabled = !saving && !removingCover, onClick = { settingsDialogOpen = false }) {
                            Text("Cancel", color = hk.inkSecondary, fontWeight = FontWeight.SemiBold)
                        }
                    }
                },
            )
        }

        if (leaveGroupConfirmOpen) {
            AlertDialog(
                onDismissRequest = { if (!leavingGroup) leaveGroupConfirmOpen = false },
                containerColor = hk.card,
                title = { Text("Leave group?", fontWeight = FontWeight.Bold, color = hk.inkPrimary) },
                text = {
                    Text(
                        "Are you sure you want to leave \"${group.name}\"? All balances are settled. You will need a new invite link to rejoin later.",
                        color = hk.inkSecondary,
                        fontSize = 13.sp,
                        lineHeight = 19.sp,
                    )
                },
                confirmButton = {
                    Button(
                        enabled = !leavingGroup,
                        colors = ButtonDefaults.buttonColors(containerColor = hk.crimson, contentColor = Color.White),
                        shape = RoundedCornerShape(10.dp),
                        onClick = {
                            leavingGroup = true
                            scope.launch {
                                try {
                                    api.leaveGroup(groupId)
                                    cacheStore.removeGroup(groupId)
                                    leaveGroupConfirmOpen = false
                                    settingsDialogOpen = false
                                    showMessage("Left group", "You left \"${group.name}\".", ToastKind.INFO)
                                    onBack()
                                } catch (e: Exception) {
                                    showMessage("Cannot leave group", e.message ?: "Please try again.", ToastKind.ERROR)
                                } finally {
                                    leavingGroup = false
                                }
                            }
                        },
                    ) { Text(if (leavingGroup) "Leaving..." else "Leave Group", fontWeight = FontWeight.Bold) }
                },
                dismissButton = {
                    TextButton(enabled = !leavingGroup, onClick = { leaveGroupConfirmOpen = false }) {
                        Text("Cancel", color = hk.inkSecondary, fontWeight = FontWeight.SemiBold)
                    }
                },
            )
        }

        if (deleteGroupConfirmOpen) {
            AlertDialog(
                onDismissRequest = { if (!deletingGroup) deleteGroupConfirmOpen = false },
                containerColor = hk.card,
                title = { Text("Delete group?", fontWeight = FontWeight.Bold, color = hk.inkPrimary) },
                text = {
                    Text(
                        "Permanently delete \"${group.name}\" for all members? All balances are settled, active invite links will be revoked, and this cannot be undone.",
                        color = hk.inkSecondary,
                        fontSize = 13.sp,
                        lineHeight = 19.sp,
                    )
                },
                confirmButton = {
                    Button(
                        enabled = !deletingGroup,
                        colors = ButtonDefaults.buttonColors(containerColor = hk.crimson, contentColor = Color.White),
                        shape = RoundedCornerShape(10.dp),
                        onClick = {
                            deletingGroup = true
                            scope.launch {
                                try {
                                    api.deleteGroup(groupId)
                                    cacheStore.removeGroup(groupId)
                                    deleteGroupConfirmOpen = false
                                    settingsDialogOpen = false
                                    showMessage("Group deleted", "\"${group.name}\" has been permanently deleted.", ToastKind.INFO)
                                    onBack()
                                } catch (e: Exception) {
                                    showMessage("Cannot delete group", e.message ?: "Please try again.", ToastKind.ERROR)
                                } finally {
                                    deletingGroup = false
                                }
                            }
                        },
                    ) { Text(if (deletingGroup) "Deleting..." else "Delete Group", fontWeight = FontWeight.Bold) }
                },
                dismissButton = {
                    TextButton(enabled = !deletingGroup, onClick = { deleteGroupConfirmOpen = false }) {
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
            val initialFilterDate = filterSpecificDate ?: todayDate
            if (calendarSystem == CalendarSystem.BS) {
                BsDatePickerDialog(
                    initialDate = initialFilterDate,
                    minDate = threeMonthsAgo,
                    onDismiss = { filterDatePickerOpen = false },
                    onSelect = { picked ->
                        filterSpecificDate = picked
                        dateFilterMode = TxDateFilterMode.SPECIFIC_DATE
                        filterDatePickerOpen = false
                    },
                )
            } else {
                val minMillis = remember(threeMonthsAgo) {
                    threeMonthsAgo.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
                }
                val maxMillis = remember(todayDate) {
                    todayDate.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
                }
                val initialMillis = remember(initialFilterDate, threeMonthsAgo, todayDate) {
                    val clamped = initialFilterDate.coerceAtMost(todayDate).let {
                        if (it.isBefore(threeMonthsAgo)) threeMonthsAgo else it
                    }
                    clamped.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
                }
                val pickerState = rememberDatePickerState(
                    initialSelectedDateMillis = initialMillis,
                    yearRange = threeMonthsAgo.year..todayDate.year,
                    selectableDates = object : SelectableDates {
                        override fun isSelectableDate(utcTimeMillis: Long): Boolean =
                            utcTimeMillis in minMillis..maxMillis

                        override fun isSelectableYear(year: Int): Boolean =
                            year in threeMonthsAgo.year..todayDate.year
                    },
                )
                DatePickerDialog(
                    onDismissRequest = { filterDatePickerOpen = false },
                    confirmButton = {
                        TextButton(
                            onClick = {
                                pickerState.selectedDateMillis?.let { millis ->
                                    val picked = Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate()
                                    val clamped = picked.coerceAtMost(todayDate).let {
                                        if (it.isBefore(threeMonthsAgo)) threeMonthsAgo else it
                                    }
                                    filterSpecificDate = clamped
                                    dateFilterMode = TxDateFilterMode.SPECIFIC_DATE
                                }
                                filterDatePickerOpen = false
                            },
                        ) {
                            Text("Select", fontWeight = FontWeight.Bold, color = hk.crimsonText)
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = { filterDatePickerOpen = false }) {
                            Text("Cancel", color = hk.inkSecondary)
                        }
                    },
                ) {
                    DatePicker(state = pickerState)
                }
            }
        }

        val receipt = receiptSettlement
        if (receipt != null) {
            PaymentReceiptDialog(
                settlement = receipt,
                groupName = group.name,
                currencyCode = currency,
                fromMember = memberMap[receipt.fromMemberId],
                toMember = memberMap[receipt.toMemberId],
                confirmedByMember = receipt.confirmedByMemberId?.let { memberMap[it] },
                onDismiss = { receiptSettlement = null },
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
            Icon(Icons.AutoMirrored.Rounded.ArrowForward, null, tint = hk.brassText, modifier = Modifier.size(HisaabSizes.iconInline))
            MemberAvatar(name = toMember?.displayName ?: "?", avatarUrl = toMember?.avatarUrl, size = 28.dp, ringColor = hk.settled)
            Text(
                toMember?.displayName ?: "?",
                fontWeight = FontWeight.Bold,
                fontSize = 13.sp,
                color = hk.settledText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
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

@Immutable
private data class ExpenseCardUi(
    val expense: ExpenseDto,
    val localDate: LocalDate?,
    val category: ExpenseCategoryUi,
    val formattedTotal: String,
    val formattedDate: String,
    val loggedDate: String?,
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

    Column(
        modifier = Modifier
            .padding(horizontal = 14.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(hk.card)
            .border(1.dp, hk.border.copy(alpha = 0.7f), RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // 1. Single-pass Header: Category Icon + Title + Category/Date + Total & Actions
        Row(
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            ExpenseCategoryTile(exp.category)
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    exp.title,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 15.sp,
                    color = hk.inkPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        cat.label,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = lerp(cat.lightTint, cat.darkTint, hk.darkProgress),
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(lerp(cat.lightBg, cat.darkBg, hk.darkProgress))
                            .padding(horizontal = 8.dp, vertical = 2.dp),
                    )
                    Text(
                        ui.formattedDate,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = hk.inkSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (ui.loggedDate != null) {
                    Text(
                        "Logged ${ui.loggedDate}",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = hk.brassText,
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(hk.brassSoft)
                            .padding(horizontal = 7.dp, vertical = 2.dp),
                    )
                }
                if (exp.notes.isNotBlank()) {
                    Text(
                        exp.notes,
                        fontSize = 12.sp,
                        color = hk.inkMuted,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Column(
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    ui.formattedTotal,
                    fontFamily = JetBrainsMonoFamily,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 15.sp,
                    color = hk.inkPrimary,
                )
                if (ui.canEdit || ui.canDelete) {
                    Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                        if (ui.canEdit) {
                            IconButton(
                                onClick = onEdit,
                                modifier = Modifier.size(34.dp),
                            ) {
                                Icon(Icons.Rounded.Edit, contentDescription = "Edit", tint = hk.settledText, modifier = Modifier.size(HisaabSizes.iconButton))
                            }
                        }
                        if (ui.canDelete) {
                            IconButton(
                                onClick = onDelete,
                                modifier = Modifier.size(34.dp),
                            ) {
                                Icon(Icons.Rounded.Delete, contentDescription = "Delete", tint = hk.crimsonText, modifier = Modifier.size(HisaabSizes.iconButton))
                            }
                        }
                    }
                }
            }
        }

        // 2. Highlighted PAID BY bar (single-pass Row, 1 avatar, zero FlowRow)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(11.dp))
                .background(hk.settledSoft)
                .border(1.dp, hk.settled.copy(alpha = 0.35f), RoundedCornerShape(11.dp))
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            MemberAvatar(
                name = ui.primaryPayerName,
                avatarUrl = ui.primaryPayerAvatarUrl,
                size = 24.dp,
                ringColor = hk.settled,
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "PAID BY",
                    fontSize = 9.5.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 0.7.sp,
                    color = hk.settledText,
                )
                Text(
                    text = if (ui.extraPayersCount > 0) {
                        "${ui.primaryPayerName} +${ui.extraPayersCount} more"
                    } else {
                        ui.primaryPayerName
                    },
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = hk.inkPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (ui.primaryPayerAmount.isNotEmpty()) {
                Text(
                    text = ui.primaryPayerAmount,
                    fontFamily = JetBrainsMonoFamily,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = hk.settledText,
                )
            }
        }

        // 3. Clean SHARED AMONG bar (single-pass Column + Text, zero FlowRow, zero extra AsyncImages)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(11.dp))
                .background(hk.cardAlt)
                .border(1.dp, hk.border.copy(alpha = 0.55f), RoundedCornerShape(11.dp))
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "SHARED AMONG (${ui.splitCount})",
                    fontSize = 9.5.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 0.7.sp,
                    color = hk.inkMuted,
                )
                Text(
                    text = ui.splitTypeLabel,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    color = hk.brassText,
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(hk.brassSoft)
                        .padding(horizontal = 8.dp, vertical = 2.dp),
                )
            }
            Text(
                text = ui.splitSummary,
                fontSize = 11.5.sp,
                lineHeight = 16.sp,
                fontWeight = FontWeight.SemiBold,
                color = hk.inkSecondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun MemberRowCard(
    member: GroupMemberDto,
    myMemberId: String,
    currency: String,
) {
    val hk = LocalHisaabColors.current
    Row(
        modifier = Modifier
            .padding(horizontal = 14.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(hk.card)
            .border(1.dp, hk.border.copy(alpha = 0.7f), RoundedCornerShape(16.dp))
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
            )
            if (!member.inviteEmail.isNullOrBlank()) {
                Text(member.inviteEmail, fontSize = 11.sp, color = hk.inkMuted)
            }
        }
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
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            MemberAvatar(
                name = fromMember?.displayName ?: "?",
                avatarUrl = fromMember?.avatarUrl,
                size = 26.dp,
            )
            Text(
                fromMember?.displayName ?: "?",
                fontWeight = FontWeight.Bold,
                fontSize = 13.sp,
                color = hk.inkPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            Icon(
                Icons.AutoMirrored.Rounded.ArrowForward,
                contentDescription = null,
                tint = hk.brassText,
                modifier = Modifier.size(HisaabSizes.iconInline),
            )
            MemberAvatar(
                name = toMember?.displayName ?: "?",
                avatarUrl = toMember?.avatarUrl,
                size = 26.dp,
                ringColor = hk.settled,
            )
            Text(
                toMember?.displayName ?: "?",
                fontWeight = FontWeight.Bold,
                fontSize = 13.sp,
                color = hk.settledText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Text(
                CurrencyFormatter.format(settlement.amount, currency),
                fontFamily = JetBrainsMonoFamily,
                fontWeight = FontWeight.ExtraBold,
                fontSize = 14.sp,
                color = hk.inkPrimary,
            )
        }
        Text(
            settledTime,
            fontSize = 11.sp,
            color = hk.inkMuted,
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                PaymentMethodBadge(settlement.paymentMethod)
                Text(
                    settlement.status,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    color = statusText,
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(statusBg)
                        .padding(horizontal = 8.dp, vertical = 3.dp),
                )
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
