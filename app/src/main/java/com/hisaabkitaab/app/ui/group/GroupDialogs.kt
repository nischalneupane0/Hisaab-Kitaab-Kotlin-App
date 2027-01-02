package com.hisaabkitaab.app.ui.group

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import coil.request.CachePolicy
import coil.request.ImageRequest
import com.hisaabkitaab.app.BuildConfig
import com.hisaabkitaab.app.HisaabKitaabApp
import com.hisaabkitaab.app.core.date.BsDate
import com.hisaabkitaab.app.core.date.CalendarSystem
import com.hisaabkitaab.app.core.date.NepaliDateConverter
import com.hisaabkitaab.app.core.math.*
import com.hisaabkitaab.app.core.media.CoverImageCompressor
import com.hisaabkitaab.app.core.media.QrGallerySaver
import com.hisaabkitaab.app.data.local.LocalCacheStore
import com.hisaabkitaab.app.data.local.PaymentProof
import com.hisaabkitaab.app.data.model.*
import com.hisaabkitaab.app.data.remote.ApiClient
import com.hisaabkitaab.app.ui.components.*
import com.hisaabkitaab.app.ui.theme.HisaabSizes
import com.hisaabkitaab.app.ui.theme.JetBrainsMonoFamily
import com.hisaabkitaab.app.ui.theme.LocalCalendarSystem
import com.hisaabkitaab.app.ui.theme.LocalHisaabColors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddEditExpenseDialog(
    api: ApiClient,
    groupId: String,
    currencyCode: String,
    members: List<GroupMemberDto>,
    myMemberId: String,
    editingExpense: ExpenseDto?,
    onDismiss: () -> Unit,
    onSaved: (wasEdit: Boolean) -> Unit,
) {
    val hk = LocalHisaabColors.current
    val context = LocalContext.current
    val calendarSystem = LocalCalendarSystem.current
    val scope = rememberCoroutineScope()
    val activeMembers = remember(members) { members.filter { it.status != "LEFT" } }
    val isEditing = editingExpense != null
    val targetCurrencyCode = remember(currencyCode) { currencyCode.ifBlank { "NPR" }.uppercase() }
    val todayDate = remember { LocalDate.now() }
    val yesterdayDate = remember(todayDate) { todayDate.minusDays(1) }
    val initialExpenseDate = remember(editingExpense) {
        editingExpense?.let { NepaliDateConverter.toLocalDate(it.expenseDate) } ?: todayDate
    }

    var title by remember { mutableStateOf(editingExpense?.title ?: "") }
    var inputCurrencyCode by remember {
        mutableStateOf(if (editingExpense != null) targetCurrencyCode else "NPR")
    }
    var currencyMenuOpen by remember { mutableStateOf(false) }
    var exchangeRates by remember { mutableStateOf(ExchangeRateService.getCachedOrFallback(context)) }
    var loadingRates by remember { mutableStateOf(false) }
    var amountStr by remember {
        mutableStateOf(
            editingExpense?.let { CurrencyFormatter.fromMinorUnits(it.totalAmount, targetCurrencyCode) } ?: ""
        )
    }
    var selectedExpenseDate by remember { mutableStateOf(initialExpenseDate) }
    var datePickerOpen by remember { mutableStateOf(false) }
    var category by remember { mutableStateOf(editingExpense?.category ?: "food") }
    var notes by remember { mutableStateOf(editingExpense?.notes ?: "") }
    var splitType by remember {
        mutableStateOf(
            runCatching { SplitType.valueOf(editingExpense?.splitType ?: "EQUAL") }.getOrDefault(SplitType.EQUAL)
        )
    }
    var singlePayerId by remember {
        mutableStateOf(editingExpense?.payers?.firstOrNull()?.memberId ?: myMemberId)
    }
    var selectedIds by remember {
        mutableStateOf(
            editingExpense?.splits?.map { it.memberId }?.toSet()
                ?: activeMembers.map { it.id }.toSet()
        )
    }
    var customValues by remember {
        mutableStateOf<Map<String, String>>(
            editingExpense?.splits?.associate { s ->
                val text = when (editingExpense.splitType) {
                    "EXACT" -> CurrencyFormatter.fromMinorUnits(s.amountOwed, targetCurrencyCode)
                    "PERCENT", "SHARES" -> (s.shareValue ?: 1.0).toString()
                    else -> ""
                }
                s.memberId to text
            } ?: emptyMap()
        )
    }
    var submitting by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    fun refreshExchangeRates(force: Boolean = false) {
        val targetDateIso = selectedExpenseDate.toString()
        scope.launch {
            loadingRates = true
            try {
                exchangeRates = ExchangeRateService.getRatesForDate(
                    context = context,
                    httpClient = api.httpClient,
                    targetDateIso = targetDateIso,
                    forceRefresh = force,
                )
            } finally {
                loadingRates = false
            }
        }
    }

    LaunchedEffect(selectedExpenseDate) {
        exchangeRates = ExchangeRateService.getCachedOrFallback(context, selectedExpenseDate.toString())
        refreshExchangeRates(force = false)
    }

    val inputCurrencyMeta = remember(inputCurrencyCode) { CurrencyFormatter.getMeta(inputCurrencyCode) }
    val isForeignCurrency = inputCurrencyCode != targetCurrencyCode
    val activeConversionRate = remember(inputCurrencyCode, targetCurrencyCode, exchangeRates) {
        exchangeRates.conversionRate(inputCurrencyCode, targetCurrencyCode)
    }

    val rawInputMinor = remember(amountStr, inputCurrencyCode) {
        runCatching { CurrencyFormatter.toMinorUnits(amountStr, inputCurrencyCode) }.getOrDefault(0L)
    }

    val totalMinor = remember(amountStr, inputCurrencyCode, targetCurrencyCode, exchangeRates) {
        if (amountStr.isBlank()) 0L
        else runCatching {
            ExchangeRateService.convertToTargetMinorUnits(
                amountInput = amountStr,
                fromCurrencyCode = inputCurrencyCode,
                targetCurrencyCode = targetCurrencyCode,
                rates = exchangeRates,
            )
        }.getOrDefault(0L)
    }

    val splitPreview = remember(
        totalMinor,
        rawInputMinor,
        splitType,
        selectedIds,
        customValues,
        inputCurrencyCode,
        targetCurrencyCode,
        isForeignCurrency,
    ) {
        if (totalMinor <= 0L || selectedIds.isEmpty()) return@remember null
        if (splitType == SplitType.EXACT && isForeignCurrency) {
            val rawInputs = selectedIds.map { id ->
                id to runCatching {
                    CurrencyFormatter.toMinorUnits(customValues[id] ?: "0", inputCurrencyCode)
                }.getOrDefault(0L)
            }
            val rawSum = rawInputs.sumOf { it.second }
            if (rawSum != rawInputMinor) {
                return@remember SplitResult.Error(
                    "Exact splits sum to ${CurrencyFormatter.format(rawSum, inputCurrencyCode)}, must equal ${CurrencyFormatter.format(rawInputMinor, inputCurrencyCode)}"
                )
            }
            val shareInputs = rawInputs.map { (id, v) -> SplitParticipantInput(id, v.toDouble()) }
            SplitCalculator.calculate(totalMinor, SplitType.SHARES, shareInputs)
        } else {
            val inputs = selectedIds.map { id ->
                val v = when (splitType) {
                    SplitType.EQUAL -> null
                    SplitType.EXACT -> runCatching {
                        CurrencyFormatter.toMinorUnits(customValues[id] ?: "0", targetCurrencyCode).toDouble()
                    }.getOrDefault(0.0)
                    SplitType.PERCENT -> (customValues[id]?.toDoubleOrNull() ?: 0.0)
                    SplitType.SHARES -> (customValues[id]?.toDoubleOrNull() ?: 1.0)
                }
                SplitParticipantInput(id, v)
            }
            SplitCalculator.calculate(totalMinor, splitType, inputs)
        }
    }

    Dialog(
        onDismissRequest = { if (!submitting) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .widthIn(max = 460.dp)
                .fillMaxWidth(0.94f)
                .imePadding(),
        ) {
            val compact = maxHeight < 530.dp
            Surface(
                color = hk.card,
                shape = RoundedCornerShape(24.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = maxHeight * (if (compact) 0.96f else 0.88f))
                    .border(1.dp, hk.border, RoundedCornerShape(24.dp)),
            ) {
            Column {
                // Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(hk.cardAlt)
                        .padding(horizontal = 18.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        if (isEditing) "Edit Expense" else "Add Expense",
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 17.sp,
                        color = hk.inkPrimary,
                    )
                }
                HorizontalDivider(color = hk.border.copy(alpha = 0.6f))

                // Scrollable body
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .animateContentSize(spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow))
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    if (error != null) {
                        Surface(color = hk.crimsonSoft, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                            Text(error!!, color = hk.crimsonText, fontSize = 12.sp, modifier = Modifier.padding(10.dp))
                        }
                    }

                    OutlinedTextField(
                        value = title,
                        onValueChange = { title = it },
                        label = { Text("Description") },
                        placeholder = { Text("Dinner, Taxi, Groceries") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )

                    // Currency Picker (default NPR / Rs) + Amount Input
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box {
                            Surface(
                                onClick = { currencyMenuOpen = true },
                                color = hk.cardAlt,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .padding(top = 6.dp)
                                    .height(56.dp)
                                    .border(
                                        1.dp,
                                        if (isForeignCurrency) hk.crimson else hk.border,
                                        RoundedCornerShape(12.dp),
                                    ),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Column(horizontalAlignment = Alignment.Start) {
                                        Text(
                                            text = inputCurrencyMeta.code,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = if (isForeignCurrency) hk.crimsonText else hk.inkPrimary,
                                        )
                                        Text(
                                            text = inputCurrencyMeta.symbol.trim(),
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = hk.inkMuted,
                                        )
                                    }
                                    Icon(
                                        imageVector = if (currencyMenuOpen) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                                        contentDescription = "Select currency",
                                        tint = hk.inkSecondary,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }

                            DropdownMenu(
                                expanded = currencyMenuOpen,
                                onDismissRequest = { currencyMenuOpen = false },
                                containerColor = hk.card,
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(1.dp, hk.border),
                                shadowElevation = 8.dp,
                                offset = DpOffset(0.dp, 6.dp),
                                modifier = Modifier
                                    .width(268.dp)
                                    .heightIn(max = 310.dp),
                            ) {
                                CurrencyFormatter.supportedCurrencies.forEach { cur ->
                                    val picked = inputCurrencyCode == cur.code
                                    val curRate = exchangeRates.rateToNpr(cur.code)
                                    DropdownMenuItem(
                                        modifier = Modifier.background(
                                            if (picked) hk.crimsonSoft.copy(alpha = 0.55f) else Color.Transparent
                                        ),
                                        leadingIcon = {
                                            Box(
                                                contentAlignment = Alignment.Center,
                                                modifier = Modifier
                                                    .defaultMinSize(minWidth = 36.dp)
                                                    .height(28.dp)
                                                    .clip(RoundedCornerShape(8.dp))
                                                    .background(if (picked) hk.crimson else hk.cardAlt)
                                                    .border(
                                                        1.dp,
                                                        if (picked) hk.crimson else hk.border,
                                                        RoundedCornerShape(8.dp),
                                                    )
                                                    .padding(horizontal = 6.dp),
                                            ) {
                                                Text(
                                                    text = cur.symbol.trim(),
                                                    fontSize = 12.sp,
                                                    fontWeight = FontWeight.ExtraBold,
                                                    color = if (picked) Color.White else hk.inkPrimary,
                                                )
                                            }
                                        },
                                        text = {
                                            Column {
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                ) {
                                                    Text(
                                                        text = cur.code,
                                                        fontSize = 13.5.sp,
                                                        fontWeight = FontWeight.ExtraBold,
                                                        color = if (picked) hk.crimsonText else hk.inkPrimary,
                                                    )
                                                    Text(
                                                        text = cur.name,
                                                        fontSize = 11.5.sp,
                                                        color = hk.inkSecondary,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                    )
                                                }
                                                if (cur.code == "NPR") {
                                                    Text(
                                                        text = "Default · Nepal Rupee (Rs)",
                                                        fontSize = 10.5.sp,
                                                        color = hk.settledText,
                                                        fontWeight = FontWeight.SemiBold,
                                                    )
                                                } else if (curRate != null) {
                                                    Text(
                                                        text = "1 ${cur.code} = Rs ${ExchangeRateService.formatRateBadge(curRate)}",
                                                        fontSize = 10.5.sp,
                                                        fontFamily = JetBrainsMonoFamily,
                                                        color = hk.inkMuted,
                                                    )
                                                }
                                            }
                                        },
                                        trailingIcon = if (picked) {
                                            {
                                                Icon(
                                                    Icons.Rounded.Check,
                                                    contentDescription = null,
                                                    tint = hk.crimsonText,
                                                    modifier = Modifier.size(HisaabSizes.iconButton),
                                                )
                                            }
                                        } else null,
                                        onClick = {
                                            inputCurrencyCode = cur.code
                                            currencyMenuOpen = false
                                        },
                                    )
                                }
                            }
                        }

                        OutlinedTextField(
                            value = amountStr,
                            onValueChange = { amountStr = it },
                            label = { Text("Amount (${inputCurrencyMeta.symbol.trim()})") },
                            placeholder = { Text("0.00") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                    }

                    // Live NPR Conversion Banner when a foreign currency (INR, USD, EUR, etc.) is selected
                    if (isForeignCurrency) {
                        val rate = activeConversionRate
                        val targetLabel = if (targetCurrencyCode == "NPR") "NPR" else targetCurrencyCode
                        Surface(
                            color = hk.settledSoft.copy(alpha = 0.72f),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(1.dp, hk.settled.copy(alpha = 0.45f), RoundedCornerShape(12.dp)),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
                                    if (totalMinor > 0L && rawInputMinor > 0L) {
                                        Text(
                                            text = "${CurrencyFormatter.format(rawInputMinor, inputCurrencyCode)} $inputCurrencyCode  →  ${CurrencyFormatter.format(totalMinor, targetCurrencyCode)}",
                                            fontFamily = JetBrainsMonoFamily,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = hk.settledText,
                                        )
                                    } else {
                                        Text(
                                            text = "Auto-converts $inputCurrencyCode to $targetLabel (Rs)",
                                            fontSize = 12.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = hk.settledText,
                                        )
                                    }
                                    val rateMetaText = when {
                                        loadingRates -> "Fetching NRB rate for ${selectedExpenseDate}..."
                                        rate != null -> {
                                            val sourceTag = if (exchangeRates.isLive) {
                                                "${exchangeRates.source} · ${exchangeRates.displayStamp()}"
                                            } else {
                                                "Offline rate · ${exchangeRates.date}"
                                            }
                                            "1 $inputCurrencyCode = ${CurrencyFormatter.getMeta(targetCurrencyCode).symbol}${ExchangeRateService.formatRateBadge(rate)} ($sourceTag)"
                                        }
                                        else -> "Rate unavailable for $inputCurrencyCode"
                                    }
                                    Text(
                                        text = rateMetaText,
                                        fontSize = 11.sp,
                                        color = hk.inkSecondary,
                                    )
                                }
                                IconButton(
                                    enabled = !loadingRates,
                                    onClick = { refreshExchangeRates(force = true) },
                                    modifier = Modifier.size(34.dp),
                                ) {
                                    if (loadingRates) {
                                        CircularProgressIndicator(
                                            color = hk.settledText,
                                            strokeWidth = 2.dp,
                                            modifier = Modifier.size(16.dp),
                                        )
                                    } else {
                                        Icon(
                                            imageVector = Icons.Rounded.Refresh,
                                            contentDescription = "Refresh today's exchange rate",
                                            tint = hk.settledText,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Expense Date Selector (defaults to Today; quick Today/Yesterday pills + native calendar picker)
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("Expense Date", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = hk.inkSecondary)
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                listOf(todayDate to "Today", yesterdayDate to "Yesterday").forEach { (d, lbl) ->
                                    val active = selectedExpenseDate == d
                                    Surface(
                                        onClick = { selectedExpenseDate = d },
                                        color = if (active) hk.crimson else hk.cardAlt,
                                        shape = RoundedCornerShape(8.dp),
                                        modifier = Modifier.border(
                                            1.dp,
                                            if (active) hk.crimson else hk.border,
                                            RoundedCornerShape(8.dp),
                                        ),
                                    ) {
                                        Text(
                                            text = lbl,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = if (active) Color.White else hk.inkPrimary,
                                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                                        )
                                    }
                                }
                            }
                        }

                        Surface(
                            onClick = { datePickerOpen = true },
                            color = hk.cardAlt,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(1.dp, hk.border, RoundedCornerShape(12.dp)),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier
                                            .size(28.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(hk.crimsonSoft),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.CalendarMonth,
                                            contentDescription = null,
                                            tint = hk.crimsonText,
                                            modifier = Modifier.size(16.dp),
                                        )
                                    }
                                    Column {
                                        Text(
                                            text = NepaliDateConverter.formatLocalDate(selectedExpenseDate, calendarSystem),
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = hk.inkPrimary,
                                        )
                                        val secondaryCal = if (calendarSystem == CalendarSystem.BS) CalendarSystem.AD else CalendarSystem.BS
                                        Text(
                                            text = NepaliDateConverter.formatLocalDate(selectedExpenseDate, secondaryCal),
                                            fontSize = 11.sp,
                                            color = hk.inkMuted,
                                        )
                                    }
                                }
                                Text(
                                    text = "Pick date",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = hk.crimsonText,
                                )
                            }
                        }
                    }

                    // Category Dropdown (full-width matched menu with crisp rounded border)
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Category", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = hk.inkSecondary)
                        var categoryMenuOpen by remember { mutableStateOf(false) }
                        var categoryAnchorWidthPx by remember { mutableIntStateOf(0) }
                        val density = LocalDensity.current
                        val selectedCat = remember(category) { getExpenseCategoryUi(category) }
                        val selectedCatBg = if (hk.isDark) selectedCat.darkBg else selectedCat.lightBg
                        val selectedCatTint = if (hk.isDark) selectedCat.darkTint else selectedCat.lightTint
                        Box(modifier = Modifier.fillMaxWidth()) {
                            Surface(
                                onClick = { categoryMenuOpen = true },
                                color = hk.cardAlt,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .onGloballyPositioned { categoryAnchorWidthPx = it.size.width }
                                    .border(1.dp, hk.border, RoundedCornerShape(12.dp)),
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        modifier = Modifier.weight(1f),
                                    ) {
                                        Box(
                                            contentAlignment = Alignment.Center,
                                            modifier = Modifier
                                                .size(28.dp)
                                                .clip(RoundedCornerShape(8.dp))
                                                .background(selectedCatBg),
                                        ) {
                                            Icon(
                                                imageVector = selectedCat.icon,
                                                contentDescription = null,
                                                tint = selectedCatTint,
                                                modifier = Modifier.size(16.dp),
                                            )
                                        }
                                        Text(
                                            text = selectedCat.label,
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = hk.inkPrimary,
                                        )
                                    }
                                    Icon(
                                        imageVector = if (categoryMenuOpen) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                                        contentDescription = "Choose category",
                                        tint = hk.inkSecondary,
                                        modifier = Modifier.size(HisaabSizes.iconButton),
                                    )
                                }
                            }
                            val catMenuWidth = if (categoryAnchorWidthPx > 0) with(density) { categoryAnchorWidthPx.toDp() } else 260.dp
                            DropdownMenu(
                                expanded = categoryMenuOpen,
                                onDismissRequest = { categoryMenuOpen = false },
                                containerColor = hk.card,
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(1.dp, hk.border),
                                shadowElevation = 8.dp,
                                offset = DpOffset(0.dp, 6.dp),
                                modifier = Modifier
                                    .width(catMenuWidth)
                                    .heightIn(max = 280.dp),
                            ) {
                                EXPENSE_CATEGORIES.forEach { cat ->
                                    val picked = category == cat.id
                                    val cBg = if (hk.isDark) cat.darkBg else cat.lightBg
                                    val cTint = if (hk.isDark) cat.darkTint else cat.lightTint
                                    DropdownMenuItem(
                                        modifier = Modifier.background(if (picked) hk.crimsonSoft.copy(alpha = 0.55f) else Color.Transparent),
                                        leadingIcon = {
                                            Box(
                                                contentAlignment = Alignment.Center,
                                                modifier = Modifier
                                                    .size(28.dp)
                                                    .clip(RoundedCornerShape(8.dp))
                                                    .background(cBg),
                                            ) {
                                                Icon(
                                                    imageVector = cat.icon,
                                                    contentDescription = null,
                                                    tint = cTint,
                                                    modifier = Modifier.size(16.dp),
                                                )
                                            }
                                        },
                                        text = {
                                            Text(
                                                text = cat.label,
                                                fontSize = 14.sp,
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
                                                    modifier = Modifier.size(HisaabSizes.iconButton),
                                                )
                                            }
                                        } else null,
                                        onClick = {
                                            category = cat.id
                                            categoryMenuOpen = false
                                        },
                                    )
                                }
                            }
                        }
                    }

                    // Paid By Dropdown (full-width matched menu with profile avatars)
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Paid By", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = hk.inkSecondary)
                        var payerMenuOpen by remember { mutableStateOf(false) }
                        var payerAnchorWidthPx by remember { mutableIntStateOf(0) }
                        val density = LocalDensity.current
                        val selectedPayer = remember(activeMembers, singlePayerId) {
                            activeMembers.firstOrNull { it.id == singlePayerId } ?: activeMembers.firstOrNull()
                        }
                        Box(modifier = Modifier.fillMaxWidth()) {
                            Surface(
                                onClick = { payerMenuOpen = true },
                                color = hk.cardAlt,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .onGloballyPositioned { payerAnchorWidthPx = it.size.width }
                                    .border(1.dp, hk.border, RoundedCornerShape(12.dp)),
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        modifier = Modifier.weight(1f),
                                    ) {
                                        MemberAvatar(
                                            name = selectedPayer?.displayName ?: "?",
                                            avatarUrl = selectedPayer?.avatarUrl,
                                            size = 28.dp,
                                            ringColor = hk.settled,
                                        )
                                        Text(
                                            text = buildString {
                                                append(selectedPayer?.displayName ?: "Select payer")
                                                if (selectedPayer?.id == myMemberId) append(" (You)")
                                            },
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = hk.inkPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    Icon(
                                        imageVector = if (payerMenuOpen) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                                        contentDescription = "Choose payer",
                                        tint = hk.inkSecondary,
                                        modifier = Modifier.size(HisaabSizes.iconButton),
                                    )
                                }
                            }
                            val payerMenuWidth = if (payerAnchorWidthPx > 0) with(density) { payerAnchorWidthPx.toDp() } else 260.dp
                            DropdownMenu(
                                expanded = payerMenuOpen,
                                onDismissRequest = { payerMenuOpen = false },
                                containerColor = hk.card,
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(1.dp, hk.border),
                                shadowElevation = 8.dp,
                                offset = DpOffset(0.dp, 6.dp),
                                modifier = Modifier
                                    .width(payerMenuWidth)
                                    .heightIn(max = 280.dp),
                            ) {
                                activeMembers.forEach { m ->
                                    val picked = singlePayerId == m.id
                                    DropdownMenuItem(
                                        modifier = Modifier.background(if (picked) hk.settledSoft.copy(alpha = 0.65f) else Color.Transparent),
                                        leadingIcon = {
                                            MemberAvatar(
                                                name = m.displayName,
                                                avatarUrl = m.avatarUrl,
                                                size = 26.dp,
                                                ringColor = if (picked) hk.settled else null,
                                            )
                                        },
                                        text = {
                                            Text(
                                                text = if (m.id == myMemberId) "${m.displayName} (You)" else m.displayName,
                                                fontSize = 14.sp,
                                                fontWeight = if (picked) FontWeight.ExtraBold else FontWeight.Medium,
                                                color = if (picked) hk.settledText else hk.inkPrimary,
                                            )
                                        },
                                        trailingIcon = if (picked) {
                                            {
                                                Icon(
                                                    Icons.Rounded.Check,
                                                    contentDescription = null,
                                                    tint = hk.settledText,
                                                    modifier = Modifier.size(HisaabSizes.iconButton),
                                                )
                                            }
                                        } else null,
                                        onClick = {
                                            singlePayerId = m.id
                                            payerMenuOpen = false
                                        },
                                    )
                                }
                            }
                        }
                    }

                    // Full-width Segmented Split Method Selector (never clips)
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Split Method", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = hk.inkSecondary)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(hk.cardAlt)
                                .border(1.dp, hk.border, RoundedCornerShape(12.dp))
                                .padding(4.dp),
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            SplitType.entries.forEach { mode ->
                                val picked = splitType == mode
                                val segBg by animateColorAsState(
                                    targetValue = if (picked) hk.crimson else Color.Transparent,
                                    animationSpec = tween(200, easing = FastOutSlowInEasing),
                                    label = "splitSegBg",
                                )
                                val segFg by animateColorAsState(
                                    targetValue = if (picked) Color.White else hk.inkPrimary,
                                    animationSpec = tween(200, easing = FastOutSlowInEasing),
                                    label = "splitSegFg",
                                )
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(9.dp))
                                        .background(segBg)
                                        .clickable { splitType = mode }
                                        .padding(vertical = 8.dp),
                                ) {
                                    Text(
                                        text = when (mode) {
                                            SplitType.EQUAL -> "Equal"
                                            SplitType.EXACT -> "Exact"
                                            SplitType.PERCENT -> "%"
                                            SplitType.SHARES -> "Shares"
                                        },
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = segFg,
                                    )
                                }
                            }
                        }
                    }

                    // Participants list
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .border(1.dp, hk.border, RoundedCornerShape(14.dp)),
                    ) {
                        val previewMap = (splitPreview as? SplitResult.Success)?.splits?.associateBy { it.memberId }
                        activeMembers.forEachIndexed { idx, m ->
                            val checked = selectedIds.contains(m.id)
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        selectedIds = if (checked) selectedIds - m.id else selectedIds + m.id
                                    }
                                    .padding(horizontal = 10.dp, vertical = 6.dp),
                            ) {
                                Checkbox(
                                    checked = checked,
                                    onCheckedChange = {
                                        selectedIds = if (it) selectedIds + m.id else selectedIds - m.id
                                    },
                                )
                                MemberAvatar(name = m.displayName, avatarUrl = m.avatarUrl, size = 24.dp)
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    m.displayName,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = hk.inkPrimary,
                                    modifier = Modifier.weight(1f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (checked && splitType != SplitType.EQUAL) {
                                    OutlinedTextField(
                                        value = customValues[m.id] ?: if (splitType == SplitType.SHARES) "1" else "",
                                        onValueChange = { v -> customValues = customValues + (m.id to v) },
                                        singleLine = true,
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                        modifier = Modifier.width(80.dp),
                                    )
                                    Spacer(Modifier.width(6.dp))
                                }
                                Text(
                                    text = previewMap?.get(m.id)?.let {
                                        CurrencyFormatter.format(it.amountOwed, targetCurrencyCode)
                                    } ?: "-",
                                    fontFamily = JetBrainsMonoFamily,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = hk.inkSecondary,
                                )
                            }
                            if (idx < activeMembers.lastIndex) {
                                HorizontalDivider(color = hk.border.copy(alpha = 0.4f))
                            }
                        }
                    }

                    if (splitPreview is SplitResult.Error) {
                        Text(splitPreview.message, color = hk.brassText, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }

                    OutlinedTextField(
                        value = notes,
                        onValueChange = { notes = it },
                        label = { Text("Notes (optional)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                // Pinned Footer
                HorizontalDivider(color = hk.border.copy(alpha = 0.6f))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(hk.cardAlt)
                        .padding(start = 18.dp, end = 18.dp, top = 14.dp, bottom = 18.dp),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(enabled = !submitting, onClick = onDismiss) {
                        Text("Cancel", color = hk.inkSecondary)
                    }
                    Spacer(Modifier.width(8.dp))
                    Button(
                        enabled = !submitting && title.isNotBlank() && splitPreview is SplitResult.Success,
                        colors = ButtonDefaults.buttonColors(containerColor = hk.crimson, contentColor = Color.White),
                        shape = RoundedCornerShape(12.dp),
                        onClick = {
                            val okSplits = splitPreview as? SplitResult.Success ?: return@Button
                            submitting = true
                            error = null
                            scope.launch {
                                try {
                                    val computedExpenseDate = when {
                                        editingExpense != null && selectedExpenseDate == initialExpenseDate ->
                                            editingExpense.expenseDate
                                        editingExpense == null && selectedExpenseDate == todayDate ->
                                            null
                                        else ->
                                            NepaliDateConverter.localDateToIsoNoonNpt(selectedExpenseDate)
                                    }
                                    val finalNotes = buildString {
                                        val userNotes = notes.trim()
                                        append(userNotes)
                                        if (isForeignCurrency && rawInputMinor > 0L && activeConversionRate != null) {
                                            val fxSummary = "${CurrencyFormatter.format(rawInputMinor, inputCurrencyCode)} $inputCurrencyCode @ 1 $inputCurrencyCode = ${CurrencyFormatter.getMeta(targetCurrencyCode).symbol}${ExchangeRateService.formatRateBadge(activeConversionRate)}"
                                            if (!userNotes.contains(inputCurrencyCode, ignoreCase = true)) {
                                                if (isNotEmpty()) append(" · ")
                                                append(fxSummary)
                                            }
                                        }
                                    }.take(500)
                                    val req = ApiClient.ExpenseWriteReq(
                                        title = title.trim(),
                                        notes = finalNotes,
                                        category = category,
                                        totalAmount = totalMinor,
                                        splitType = splitType.name,
                                        expenseDate = computedExpenseDate,
                                        payers = listOf(ExpensePayerDto(singlePayerId, totalMinor)),
                                        participants = okSplits.splits.map { s ->
                                            ApiClient.ParticipantWriteDto(
                                                memberId = s.memberId,
                                                value = when (splitType) {
                                                    SplitType.EQUAL -> null
                                                    SplitType.EXACT -> s.amountOwed.toDouble()
                                                    SplitType.PERCENT, SplitType.SHARES -> s.shareValue
                                                },
                                            )
                                        },
                                    )
                                    if (editingExpense != null) {
                                        api.updateExpense(groupId, editingExpense.id, req)
                                    } else {
                                        api.createExpense(groupId, req)
                                    }
                                    onSaved(isEditing)
                                } catch (e: Exception) {
                                    error = e.message ?: "Failed to save expense"
                                } finally {
                                    submitting = false
                                }
                            }
                        },
                    ) {
                        Text(
                            if (submitting) "Saving..." else if (isEditing) "Save Changes" else "Save Expense",
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            }
        }
        }
    }

    if (datePickerOpen) {
        if (calendarSystem == CalendarSystem.BS) {
            BsDatePickerDialog(
                initialDate = selectedExpenseDate,
                onDismiss = { datePickerOpen = false },
                onSelect = { picked ->
                    selectedExpenseDate = picked
                    datePickerOpen = false
                },
            )
        } else {
            val initialMillis = remember(selectedExpenseDate, todayDate) {
                selectedExpenseDate.coerceAtMost(todayDate)
                    .atStartOfDay(ZoneOffset.UTC)
                    .toInstant()
                    .toEpochMilli()
            }
            val maxSelectableMillis = remember(todayDate) {
                todayDate.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
            }
            val pickerState = rememberDatePickerState(
                initialSelectedDateMillis = initialMillis,
                yearRange = 1918..todayDate.year,
                selectableDates = object : SelectableDates {
                    override fun isSelectableDate(utcTimeMillis: Long): Boolean =
                        utcTimeMillis <= maxSelectableMillis

                    override fun isSelectableYear(year: Int): Boolean =
                        year <= todayDate.year
                },
            )
            DatePickerDialog(
                onDismissRequest = { datePickerOpen = false },
                confirmButton = {
                    TextButton(
                        onClick = {
                            pickerState.selectedDateMillis?.let { millis ->
                                val picked = Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate()
                                selectedExpenseDate = picked.coerceAtMost(todayDate)
                            }
                            datePickerOpen = false
                        },
                    ) {
                        Text("Select", fontWeight = FontWeight.Bold, color = hk.crimsonText)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { datePickerOpen = false }) {
                        Text("Cancel", color = hk.inkSecondary)
                    }
                },
            ) {
                DatePicker(state = pickerState)
            }
        }
    }
}

@Composable
internal fun BsDatePickerDialog(
    initialDate: LocalDate,
    minDate: LocalDate? = null,
    onDismiss: () -> Unit,
    onSelect: (LocalDate) -> Unit,
) {
    val hk = LocalHisaabColors.current
    val todayAd = remember { LocalDate.now() }
    val todayBs = remember(todayAd) {
        NepaliDateConverter.adToBs(todayAd) ?: BsDate(2083, 9, 15, "Poush")
    }
    val minBs = remember(minDate) {
        minDate?.let { NepaliDateConverter.adToBs(it) }
    }
    val clampedInitial = remember(initialDate, todayAd, minDate) {
        val maxClamped = initialDate.coerceAtMost(todayAd)
        if (minDate != null && maxClamped.isBefore(minDate)) minDate else maxClamped
    }
    val initialBs = remember(clampedInitial) {
        NepaliDateConverter.adToBs(clampedInitial) ?: todayBs
    }

    var viewYear by remember(initialBs) { mutableIntStateOf(initialBs.year) }
    var viewMonth by remember(initialBs) { mutableIntStateOf(initialBs.month) }
    var pickedYear by remember(initialBs) { mutableIntStateOf(initialBs.year) }
    var pickedMonth by remember(initialBs) { mutableIntStateOf(initialBs.month) }
    var pickedDay by remember(initialBs) { mutableIntStateOf(initialBs.day) }

    var monthMenuOpen by remember { mutableStateOf(false) }
    var yearMenuOpen by remember { mutableStateOf(false) }

    val daysInMonth = remember(viewYear, viewMonth) {
        NepaliDateConverter.daysInBsMonth(viewYear, viewMonth)
    }
    // 0 = Sunday .. 6 = Saturday (matching official Nepali calendar layout)
    val startOffset = remember(viewYear, viewMonth) {
        val firstAd = NepaliDateConverter.bsToAd(viewYear, viewMonth, 1)
        if (firstAd == null) 0 else firstAd.dayOfWeek.value % 7
    }
    val pickedAd = remember(pickedYear, pickedMonth, pickedDay, todayAd, minDate) {
        val raw = (NepaliDateConverter.bsToAd(pickedYear, pickedMonth, pickedDay) ?: clampedInitial)
            .coerceAtMost(todayAd)
        if (minDate != null && raw.isBefore(minDate)) minDate else raw
    }
    val minSelectableYear = (minBs?.year ?: NepaliDateConverter.MIN_BS_YEAR).coerceAtLeast(NepaliDateConverter.MIN_BS_YEAR)
    val monthNames = NepaliDateConverter.bsMonthNames
    val yearOptions = remember(todayBs.year, minSelectableYear) {
        (todayBs.year downTo minSelectableYear).toList()
    }
    val canPrev = if (minBs != null) {
        viewYear > minBs.year || (viewYear == minBs.year && viewMonth > minBs.month)
    } else {
        viewYear > NepaliDateConverter.MIN_BS_YEAR || viewMonth > 1
    }
    val canNext = viewYear < todayBs.year || (viewYear == todayBs.year && viewMonth < todayBs.month)

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            color = hk.card,
            shape = RoundedCornerShape(24.dp),
            tonalElevation = 8.dp,
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .widthIn(max = 360.dp)
                .border(1.dp, hk.border, RoundedCornerShape(24.dp)),
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                // Branded Bikram Sambat Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(hk.crimson)
                        .padding(horizontal = 18.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "BIKRAM SAMBAT CALENDAR",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = 0.8.sp,
                            color = Color.White.copy(alpha = 0.82f),
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = "${monthNames[(pickedMonth - 1).coerceIn(0, 11)]} $pickedDay, $pickedYear BS",
                            fontSize = 18.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = Color.White,
                        )
                        Text(
                            text = "${NepaliDateConverter.formatLocalDate(pickedAd, CalendarSystem.AD)} AD",
                            fontSize = 11.sp,
                            color = Color.White.copy(alpha = 0.86f),
                        )
                    }
                    Surface(
                        onClick = {
                            viewYear = todayBs.year
                            viewMonth = todayBs.month
                            pickedYear = todayBs.year
                            pickedMonth = todayBs.month
                            pickedDay = todayBs.day
                        },
                        color = Color.White.copy(alpha = 0.18f),
                        shape = RoundedCornerShape(10.dp),
                    ) {
                        Text(
                            text = "Today",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        )
                    }
                }

                // Month & Year Controls
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(hk.cardAlt)
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(
                        enabled = canPrev,
                        onClick = {
                            if (viewMonth > 1) {
                                viewMonth -= 1
                            } else if (viewYear > NepaliDateConverter.MIN_BS_YEAR) {
                                viewYear -= 1
                                viewMonth = 12
                            }
                        },
                    ) {
                        Icon(
                            Icons.Rounded.ChevronLeft,
                            contentDescription = "Previous month",
                            tint = if (canPrev) hk.inkPrimary else hk.inkMuted.copy(alpha = 0.4f),
                        )
                    }

                    val density = LocalDensity.current
                    val monthScrollState = rememberScrollState()
                    val yearScrollState = rememberScrollState()

                    LaunchedEffect(monthMenuOpen) {
                        if (monthMenuOpen) {
                            val itemPx = with(density) { 48.dp.roundToPx() }
                            val idx = (viewMonth - 1).coerceAtLeast(0)
                            monthScrollState.scrollTo(((idx - 1).coerceAtLeast(0)) * itemPx)
                        }
                    }
                    LaunchedEffect(yearMenuOpen) {
                        if (yearMenuOpen) {
                            val itemPx = with(density) { 48.dp.roundToPx() }
                            val idx = yearOptions.indexOf(viewYear).coerceAtLeast(0)
                            yearScrollState.scrollTo(((idx - 1).coerceAtLeast(0)) * itemPx)
                        }
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box {
                            Surface(
                                onClick = { monthMenuOpen = true },
                                color = hk.card,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.border(1.dp, hk.border, RoundedCornerShape(10.dp)),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                ) {
                                    Text(
                                        text = monthNames[(viewMonth - 1).coerceIn(0, 11)],
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = hk.inkPrimary,
                                    )
                                    Icon(
                                        if (monthMenuOpen) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                                        contentDescription = null,
                                        tint = hk.inkSecondary,
                                        modifier = Modifier.size(16.dp),
                                    )
                                }
                            }
                            DropdownMenu(
                                expanded = monthMenuOpen,
                                onDismissRequest = { monthMenuOpen = false },
                                scrollState = monthScrollState,
                                containerColor = hk.card,
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(1.dp, hk.border),
                                shadowElevation = 8.dp,
                                offset = DpOffset(0.dp, 6.dp),
                                modifier = Modifier
                                    .widthIn(min = 148.dp)
                                    .heightIn(max = 260.dp),
                            ) {
                                monthNames.forEachIndexed { idx, name ->
                                    val mNum = idx + 1
                                    val monthDisabled =
                                        (viewYear == todayBs.year && mNum > todayBs.month) ||
                                        (minBs != null && viewYear == minBs.year && mNum < minBs.month)
                                    val isCurrentMonth = mNum == viewMonth
                                    DropdownMenuItem(
                                        enabled = !monthDisabled,
                                        modifier = Modifier.background(if (isCurrentMonth) hk.crimsonSoft.copy(alpha = 0.6f) else Color.Transparent),
                                        text = {
                                            Text(
                                                text = name,
                                                fontWeight = if (isCurrentMonth) FontWeight.ExtraBold else FontWeight.Medium,
                                                color = when {
                                                    monthDisabled -> hk.inkMuted.copy(alpha = 0.35f)
                                                    isCurrentMonth -> hk.crimsonText
                                                    else -> hk.inkPrimary
                                                },
                                            )
                                        },
                                        trailingIcon = if (isCurrentMonth) {
                                            { Icon(Icons.Rounded.Check, null, tint = hk.crimsonText, modifier = Modifier.size(16.dp)) }
                                        } else null,
                                        onClick = {
                                            if (!monthDisabled) {
                                                viewMonth = mNum
                                                monthMenuOpen = false
                                            }
                                        },
                                    )
                                }
                            }
                        }

                        Box {
                            Surface(
                                onClick = { yearMenuOpen = true },
                                color = hk.card,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.border(1.dp, hk.border, RoundedCornerShape(10.dp)),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                ) {
                                    Text(
                                        text = "$viewYear",
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = hk.inkPrimary,
                                    )
                                    Icon(
                                        if (yearMenuOpen) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                                        contentDescription = null,
                                        tint = hk.inkSecondary,
                                        modifier = Modifier.size(16.dp),
                                    )
                                }
                            }
                            DropdownMenu(
                                expanded = yearMenuOpen,
                                onDismissRequest = { yearMenuOpen = false },
                                scrollState = yearScrollState,
                                containerColor = hk.card,
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(1.dp, hk.border),
                                shadowElevation = 8.dp,
                                offset = DpOffset(0.dp, 6.dp),
                                modifier = Modifier
                                    .widthIn(min = 128.dp)
                                    .heightIn(max = 260.dp),
                            ) {
                                yearOptions.forEach { yr ->
                                    val isCurrentYear = yr == viewYear
                                    DropdownMenuItem(
                                        modifier = Modifier.background(if (isCurrentYear) hk.crimsonSoft.copy(alpha = 0.6f) else Color.Transparent),
                                        text = {
                                            Text(
                                                text = "$yr BS",
                                                fontWeight = if (isCurrentYear) FontWeight.ExtraBold else FontWeight.Medium,
                                                color = if (isCurrentYear) hk.crimsonText else hk.inkPrimary,
                                            )
                                        },
                                        trailingIcon = if (isCurrentYear) {
                                            { Icon(Icons.Rounded.Check, null, tint = hk.crimsonText, modifier = Modifier.size(16.dp)) }
                                        } else null,
                                        onClick = {
                                            viewYear = yr
                                            if (yr == todayBs.year && viewMonth > todayBs.month) {
                                                viewMonth = todayBs.month
                                            } else if (minBs != null && yr == minBs.year && viewMonth < minBs.month) {
                                                viewMonth = minBs.month
                                            }
                                            yearMenuOpen = false
                                        },
                                    )
                                }
                            }
                        }
                    }

                    IconButton(
                        enabled = canNext,
                        onClick = {
                            if (viewMonth < 12) {
                                viewMonth += 1
                            } else if (viewYear < NepaliDateConverter.MAX_BS_YEAR) {
                                viewYear += 1
                                viewMonth = 1
                            }
                        },
                    ) {
                        Icon(
                            Icons.Rounded.ChevronRight,
                            contentDescription = "Next month",
                            tint = if (canNext) hk.inkPrimary else hk.inkMuted.copy(alpha = 0.4f),
                        )
                    }
                }

                // Weekday Labels + Calendar Day Grid (Sun..Sat)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    val weekdays = listOf("Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat")
                    Row(modifier = Modifier.fillMaxWidth()) {
                        weekdays.forEachIndexed { idx, wd ->
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.weight(1f),
                            ) {
                                Text(
                                    text = wd,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = if (idx == 6) hk.crimsonText else hk.inkMuted,
                                )
                            }
                        }
                    }

                    val totalCells = startOffset + daysInMonth
                    val rows = (totalCells + 6) / 7
                    for (r in 0 until rows) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            for (c in 0 until 7) {
                                val cellIndex = r * 7 + c
                                val dayNum = cellIndex - startOffset + 1
                                if (dayNum !in 1..daysInMonth) {
                                    Box(modifier = Modifier.weight(1f).height(38.dp))
                                } else {
                                    val isSelected = viewYear == pickedYear && viewMonth == pickedMonth && dayNum == pickedDay
                                    val isToday = viewYear == todayBs.year && viewMonth == todayBs.month && dayNum == todayBs.day
                                    val isFuture = viewYear > todayBs.year ||
                                        (viewYear == todayBs.year && viewMonth > todayBs.month) ||
                                        (viewYear == todayBs.year && viewMonth == todayBs.month && dayNum > todayBs.day)
                                    val isBeforeMin = minBs != null && (
                                        viewYear < minBs.year ||
                                            (viewYear == minBs.year && viewMonth < minBs.month) ||
                                            (viewYear == minBs.year && viewMonth == minBs.month && dayNum < minBs.day)
                                        )
                                    val isDisabled = isFuture || isBeforeMin
                                    val isSaturday = c == 6
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(38.dp)
                                            .clip(CircleShape)
                                            .background(
                                                when {
                                                    isSelected && !isDisabled -> hk.crimson
                                                    isToday -> hk.settledSoft
                                                    else -> Color.Transparent
                                                }
                                            )
                                            .then(
                                                if (isToday && !isSelected) {
                                                    Modifier.border(1.5.dp, hk.settled, CircleShape)
                                                } else Modifier
                                            )
                                            .clickable(enabled = !isDisabled) {
                                                pickedYear = viewYear
                                                pickedMonth = viewMonth
                                                pickedDay = dayNum
                                            },
                                    ) {
                                        Text(
                                            text = "$dayNum",
                                            fontSize = 13.sp,
                                            fontWeight = if (isSelected || isToday) FontWeight.ExtraBold else FontWeight.SemiBold,
                                            color = when {
                                                isDisabled -> hk.inkMuted.copy(alpha = 0.28f)
                                                isSelected -> Color.White
                                                isToday -> hk.settledText
                                                isSaturday -> hk.crimsonText
                                                else -> hk.inkPrimary
                                            },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                HorizontalDivider(color = hk.border.copy(alpha = 0.5f))

                // Dialog Actions
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(hk.cardAlt)
                        .padding(start = 18.dp, end = 18.dp, top = 14.dp, bottom = 18.dp),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(onClick = onDismiss) {
                        Text("Cancel", color = hk.inkSecondary, fontWeight = FontWeight.SemiBold)
                    }
                    Spacer(Modifier.width(6.dp))
                    Button(
                        onClick = { onSelect(pickedAd) },
                        colors = ButtonDefaults.buttonColors(containerColor = hk.crimson, contentColor = Color.White),
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        Text("Select", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
fun SettleUpDialog(
    api: ApiClient,
    cacheStore: LocalCacheStore,
    groupId: String,
    currencyCode: String,
    autoConfirm: Boolean,
    members: List<GroupMemberDto>,
    myMemberId: String,
    myRole: String,
    initialFromMemberId: String?,
    initialToMemberId: String?,
    initialAmountMinor: Long?,
    oneGoMode: Boolean,
    onDismiss: () -> Unit,
    onSettled: (SettlementDto) -> Unit,
) {
    val hk = LocalHisaabColors.current
    val toast = LocalToastController.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val activeMembers = remember(members) { members.filter { it.status != "LEFT" } }
    val myBalance = remember(activeMembers, myMemberId) {
        activeMembers.firstOrNull { it.id == myMemberId }?.netBalance ?: 0L
    }
    val canPaySelf = myBalance < 0L || oneGoMode
    val currencySymbol = CurrencyFormatter.getMeta(currencyCode).symbol

    val defaultFromId = remember(activeMembers, initialFromMemberId, myMemberId, canPaySelf) {
        when {
            !initialFromMemberId.isNullOrBlank() && (initialFromMemberId != myMemberId || canPaySelf) -> initialFromMemberId
            canPaySelf -> myMemberId
            else -> activeMembers.firstOrNull { it.id != myMemberId && it.netBalance < 0L }?.id
                ?: activeMembers.firstOrNull { it.id != myMemberId }?.id
                ?: myMemberId
        }
    }

    var fromId by remember { mutableStateOf(defaultFromId) }
    var toId by remember {
        mutableStateOf(
            initialToMemberId?.takeIf { it != defaultFromId }
                ?: if (!canPaySelf && defaultFromId != myMemberId) myMemberId
                else activeMembers.firstOrNull { it.id != defaultFromId }?.id.orEmpty()
        )
    }
    var amountStr by remember {
        mutableStateOf(
            initialAmountMinor?.takeIf { it > 0L }?.let { CurrencyFormatter.fromMinorUnits(it, currencyCode) } ?: ""
        )
    }
    var paymentMethod by remember { mutableStateOf("ESEWA") }
    var note by remember { mutableStateOf("") }
    var proofImageUri by remember { mutableStateOf<Uri?>(null) }
    var uploadingProof by remember { mutableStateOf(false) }
    var submitting by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    val proofPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri -> if (uri != null) proofImageUri = uri }

    val fromMember = activeMembers.firstOrNull { it.id == fromId }
    val toMember = activeMembers.firstOrNull { it.id == toId }
    val isMarkReceived = toMember?.id == myMemberId

    // Fetch & locally cache receiver's uploaded payment QRs (works online & offline)
    val qrCacheByMember = remember { mutableStateMapOf<String, List<PaymentQrDto>>() }
    val qrBytesCache = remember { mutableStateMapOf<String, ByteArray>() }
    var loadingReceiverQrs by remember { mutableStateOf(false) }
    var downloadingQr by remember { mutableStateOf(false) }
    var fullQrPreviewOpen by remember { mutableStateOf(false) }

    val isQrCapableMethod = paymentMethod == "ESEWA" || paymentMethod == "KHALTI" || paymentMethod == "BANK"

    LaunchedEffect(toId, isMarkReceived) {
        if (toId.isBlank()) {
            loadingReceiverQrs = false
            return@LaunchedEffect
        }
        if (isMarkReceived) {
            val myLocal = cacheStore.getMyPaymentQrs()
            if (myLocal != null) {
                qrCacheByMember[toId] = myLocal
            }
            loadingReceiverQrs = false
            runCatching {
                val res = api.listMyPaymentQrs()
                qrCacheByMember[toId] = res.qrs
                cacheStore.saveMyPaymentQrs(res.qrs)
            }
            return@LaunchedEffect
        }
        // Immediately hydrate from encrypted local cache so QRs render offline in 0 ms
        val localList = cacheStore.getMemberPaymentQrs(groupId, toId)
        if (localList != null && !qrCacheByMember.containsKey(toId)) {
            qrCacheByMember[toId] = localList
            for (qr in localList) {
                val imgKey = "member_${toId}_${qr.method.uppercase()}"
                cacheStore.getQrImageBytes(imgKey)?.let { qrBytesCache[imgKey] = it }
            }
        }
        if (qrCacheByMember.containsKey(toId) && localList == null) {
            loadingReceiverQrs = false
            return@LaunchedEffect
        }
        loadingReceiverQrs = localList == null
        try {
            val res = api.getMemberPaymentQrs(groupId, toId)
            qrCacheByMember[toId] = res.qrs
            cacheStore.saveMemberPaymentQrs(groupId, toId, res.qrs)
            for (qr in res.qrs) {
                val imgKey = "member_${toId}_${qr.method.uppercase()}"
                val bytes = cacheStore.ensureQrImageCached(api, imgKey, qr.updatedAt, qr.qrUrl)
                if (bytes != null) {
                    qrBytesCache[imgKey] = bytes
                }
            }
        } catch (_: Exception) {
            if (!qrCacheByMember.containsKey(toId)) {
                qrCacheByMember[toId] = emptyList()
            }
        } finally {
            loadingReceiverQrs = false
        }
    }

    val receiverQrs = qrCacheByMember[toId].orEmpty()
    val activeReceiverQr = remember(receiverQrs, paymentMethod, isQrCapableMethod) {
        if (isQrCapableMethod) {
            receiverQrs.firstOrNull { it.method.equals(paymentMethod, ignoreCase = true) }
        } else null
    }
    val activeReceiverQrUrl = remember(activeReceiverQr?.qrUrl) {
        api.resolveAssetUrl(activeReceiverQr?.qrUrl)
    }
    val activeReceiverQrBytes = activeReceiverQr?.let { qr ->
        qrBytesCache["member_${toId}_${qr.method.uppercase()}"]
    }
    val activeReceiverQrModel: Any? = activeReceiverQrBytes ?: activeReceiverQrUrl
    val selectedMethodLabel = remember(paymentMethod) {
        PAYMENT_METHOD_OPTIONS.firstOrNull { it.id == paymentMethod }?.label ?: paymentMethod
    }

    fun triggerDownloadReceiverQr() {
        val url = activeReceiverQrUrl
        val cachedBytes = activeReceiverQrBytes
        if (url.isNullOrBlank() && cachedBytes == null) return
        val receiverName = toMember?.displayName ?: "Friend"
        if (downloadingQr) return
        downloadingQr = true
        scope.launch {
            val result = QrGallerySaver.saveQrToGallery(
                context = context,
                imageHttpClient = api.imageHttpClient,
                qrImageUrl = url,
                displayName = receiverName,
                methodLabel = selectedMethodLabel,
                cachedBytes = cachedBytes,
            )
            downloadingQr = false
            if (result.isSuccess) {
                toast.show(
                    title = "QR saved to Gallery!",
                    body = "Open $selectedMethodLabel and scan from Gallery to pay $receiverName.",
                    kind = ToastKind.SUCCESS,
                )
            } else {
                toast.show(
                    title = "Could not save QR",
                    body = result.exceptionOrNull()?.message ?: "Please try again.",
                    kind = ToastKind.ERROR,
                )
            }
        }
    }

    Dialog(
        onDismissRequest = { if (!submitting) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .widthIn(max = 460.dp)
                .fillMaxWidth(0.94f)
                .imePadding(),
        ) {
            val compact = maxHeight < 530.dp
            Surface(
                color = hk.card,
                shape = RoundedCornerShape(24.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = maxHeight * (if (compact) 0.96f else 0.88f))
                    .border(1.dp, hk.border, RoundedCornerShape(24.dp)),
            ) {
            Column {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(hk.cardAlt)
                        .padding(horizontal = 18.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = when {
                            oneGoMode -> "Settle All in One Go"
                            isMarkReceived -> "Mark Payment Received"
                            else -> "Record a Settlement"
                        },
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 17.sp,
                        color = hk.inkPrimary,
                    )
                }
                HorizontalDivider(color = hk.border.copy(alpha = 0.6f))

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    if (error != null) {
                        Surface(color = hk.crimsonSoft, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                            Text(error!!, color = hk.crimsonText, fontSize = 12.sp, modifier = Modifier.padding(10.dp))
                        }
                    }

                    // Payer & Receiver Dropdowns (full-width with profile avatars, no horizontal cutoff)
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        val eligiblePayers = activeMembers.filter { m ->
                            if (m.id == myMemberId && !canPaySelf) return@filter false
                            m.id == myMemberId || toId == myMemberId ||
                                (myRole == "ADMIN" && (m.status == "SHADOW" || toMember?.status == "SHADOW"))
                        }
                        var payerDropdownOpen by remember { mutableStateOf(false) }
                        var settlePayerWidthPx by remember { mutableIntStateOf(0) }
                        val settlePayerDensity = LocalDensity.current
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("Payer", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = hk.inkSecondary)
                            Box(modifier = Modifier.fillMaxWidth()) {
                                Surface(
                                    onClick = { payerDropdownOpen = true },
                                    color = hk.cardAlt,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .onGloballyPositioned { settlePayerWidthPx = it.size.width }
                                        .border(1.dp, hk.border, RoundedCornerShape(12.dp)),
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                                            modifier = Modifier.weight(1f),
                                        ) {
                                            MemberAvatar(
                                                name = fromMember?.displayName ?: "?",
                                                avatarUrl = fromMember?.avatarUrl,
                                                size = 28.dp,
                                            )
                                            Text(
                                                text = buildString {
                                                    append(fromMember?.displayName ?: "Select payer")
                                                    if (fromMember?.id == myMemberId) append(" (You)")
                                                },
                                                fontSize = 14.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = hk.inkPrimary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                        Icon(
                                            if (payerDropdownOpen) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                                            contentDescription = "Choose payer",
                                            tint = hk.inkSecondary,
                                            modifier = Modifier.size(HisaabSizes.iconButton),
                                        )
                                    }
                                }
                                val settlePayerMenuWidth = if (settlePayerWidthPx > 0) with(settlePayerDensity) { settlePayerWidthPx.toDp() } else 260.dp
                                DropdownMenu(
                                    expanded = payerDropdownOpen,
                                    onDismissRequest = { payerDropdownOpen = false },
                                    containerColor = hk.card,
                                    shape = RoundedCornerShape(14.dp),
                                    border = BorderStroke(1.dp, hk.border),
                                    shadowElevation = 8.dp,
                                    offset = DpOffset(0.dp, 6.dp),
                                    modifier = Modifier
                                        .width(settlePayerMenuWidth)
                                        .heightIn(max = 260.dp),
                                ) {
                                    eligiblePayers.forEach { m ->
                                        val picked = fromId == m.id
                                        DropdownMenuItem(
                                            modifier = Modifier.background(if (picked) hk.crimsonSoft.copy(alpha = 0.55f) else Color.Transparent),
                                            leadingIcon = {
                                                MemberAvatar(name = m.displayName, avatarUrl = m.avatarUrl, size = 26.dp)
                                            },
                                            text = {
                                                Text(
                                                    text = if (m.id == myMemberId) "${m.displayName} (You)" else m.displayName,
                                                    fontSize = 14.sp,
                                                    fontWeight = if (picked) FontWeight.ExtraBold else FontWeight.Medium,
                                                    color = if (picked) hk.crimsonText else hk.inkPrimary,
                                                )
                                            },
                                            trailingIcon = if (picked) {
                                                { Icon(Icons.Rounded.Check, null, tint = hk.crimsonText, modifier = Modifier.size(HisaabSizes.iconButton)) }
                                            } else null,
                                            onClick = {
                                                fromId = m.id
                                                if (toId == m.id) {
                                                    toId = activeMembers.firstOrNull { it.id != m.id }?.id.orEmpty()
                                                }
                                                payerDropdownOpen = false
                                            },
                                        )
                                    }
                                }
                            }
                        }

                        val eligibleReceivers = activeMembers.filter { m ->
                            m.id != fromId && (fromId == myMemberId || m.id == myMemberId ||
                                (myRole == "ADMIN" && (m.status == "SHADOW" || fromMember?.status == "SHADOW")))
                        }
                        var receiverDropdownOpen by remember { mutableStateOf(false) }
                        var settleReceiverWidthPx by remember { mutableIntStateOf(0) }
                        val settleReceiverDensity = LocalDensity.current
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("Receiver", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = hk.inkSecondary)
                            Box(modifier = Modifier.fillMaxWidth()) {
                                Surface(
                                    onClick = { receiverDropdownOpen = true },
                                    color = hk.cardAlt,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .onGloballyPositioned { settleReceiverWidthPx = it.size.width }
                                        .border(1.dp, hk.border, RoundedCornerShape(12.dp)),
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                                            modifier = Modifier.weight(1f),
                                        ) {
                                            MemberAvatar(
                                                name = toMember?.displayName ?: "?",
                                                avatarUrl = toMember?.avatarUrl,
                                                size = 28.dp,
                                                ringColor = hk.settled,
                                            )
                                            Text(
                                                text = buildString {
                                                    append(toMember?.displayName ?: "Select receiver")
                                                    if (toMember?.id == myMemberId) append(" (You)")
                                                },
                                                fontSize = 14.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = hk.inkPrimary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                        Icon(
                                            if (receiverDropdownOpen) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                                            contentDescription = "Choose receiver",
                                            tint = hk.inkSecondary,
                                            modifier = Modifier.size(HisaabSizes.iconButton),
                                        )
                                    }
                                }
                                val settleReceiverMenuWidth = if (settleReceiverWidthPx > 0) with(settleReceiverDensity) { settleReceiverWidthPx.toDp() } else 260.dp
                                DropdownMenu(
                                    expanded = receiverDropdownOpen,
                                    onDismissRequest = { receiverDropdownOpen = false },
                                    containerColor = hk.card,
                                    shape = RoundedCornerShape(14.dp),
                                    border = BorderStroke(1.dp, hk.border),
                                    shadowElevation = 8.dp,
                                    offset = DpOffset(0.dp, 6.dp),
                                    modifier = Modifier
                                        .width(settleReceiverMenuWidth)
                                        .heightIn(max = 260.dp),
                                ) {
                                    eligibleReceivers.forEach { m ->
                                        val picked = toId == m.id
                                        DropdownMenuItem(
                                            modifier = Modifier.background(if (picked) hk.settledSoft.copy(alpha = 0.65f) else Color.Transparent),
                                            leadingIcon = {
                                                MemberAvatar(
                                                    name = m.displayName,
                                                    avatarUrl = m.avatarUrl,
                                                    size = 26.dp,
                                                    ringColor = hk.settled,
                                                )
                                            },
                                            text = {
                                                Text(
                                                    text = if (m.id == myMemberId) "${m.displayName} (You)" else m.displayName,
                                                    fontSize = 14.sp,
                                                    fontWeight = if (picked) FontWeight.ExtraBold else FontWeight.Medium,
                                                    color = if (picked) hk.settledText else hk.inkPrimary,
                                                )
                                            },
                                            trailingIcon = if (picked) {
                                                { Icon(Icons.Rounded.Check, null, tint = hk.settledText, modifier = Modifier.size(HisaabSizes.iconButton)) }
                                            } else null,
                                            onClick = {
                                                toId = m.id
                                                receiverDropdownOpen = false
                                            },
                                        )
                                    }
                                }
                            }
                        }
                    }

                    OutlinedTextField(
                        value = amountStr,
                        onValueChange = { amountStr = it },
                        label = { Text("Amount ($currencySymbol)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )

                    // 5 Official Payment Method Cards (Bank, eSewa, Khalti, IME Pay, Cash)
                    val receiverBankName = remember(receiverQrs) {
                        receiverQrs.firstOrNull { it.method.equals("BANK", ignoreCase = true) }?.bankName
                            ?.takeIf { it.isNotBlank() }
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Payment Method", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = hk.inkSecondary)
                        PAYMENT_METHOD_OPTIONS.chunked(2).forEach { rowItems ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(IntrinsicSize.Max),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                rowItems.forEach { opt ->
                                    val picked = paymentMethod == opt.id
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        modifier = Modifier
                                            .weight(1f)
                                            .fillMaxHeight()
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(if (picked) opt.accentColor.copy(alpha = 0.14f) else hk.cardAlt)
                                            .border(
                                                if (picked) 2.dp else 1.dp,
                                                if (picked) opt.accentColor else hk.border,
                                                RoundedCornerShape(12.dp),
                                            )
                                            .clickable { paymentMethod = opt.id }
                                            .padding(horizontal = 12.dp, vertical = 10.dp),
                                    ) {
                                        val isBankWithSelection = opt.id == "BANK" && receiverBankName != null
                                        PaymentMethodLogo(
                                            method = opt.id,
                                            bankName = if (opt.id == "BANK") receiverBankName else null,
                                            size = HisaabSizes.paymentLogoCard,
                                        )
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = if (isBankWithSelection) receiverBankName!! else opt.label,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = if (isBankWithSelection) 12.sp else 13.sp,
                                                color = hk.inkPrimary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            if (isBankWithSelection) {
                                                Text(
                                                    text = "Bank",
                                                    fontSize = 10.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = hk.inkMuted,
                                                    maxLines = 1,
                                                )
                                            }
                                        }
                                        if (picked) {
                                            Icon(Icons.Rounded.CheckCircle, null, tint = hk.settled, modifier = Modifier.size(HisaabSizes.iconButton))
                                        }
                                    }
                                }
                                if (rowItems.size == 1) Spacer(Modifier.weight(1f))
                            }
                        }
                    }

                    // Receiver's Payment QR Card (shown to payer when paying via eSewa / Khalti / Bank)
                    if (!isMarkReceived && isQrCapableMethod && toMember != null) {
                        Surface(
                            color = hk.cardAlt,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(1.dp, hk.border, RoundedCornerShape(16.dp)),
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                when {
                                    loadingReceiverQrs -> {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            modifier = Modifier.padding(vertical = 4.dp),
                                        ) {
                                            CircularProgressIndicator(
                                                color = hk.settled,
                                                strokeWidth = 2.dp,
                                                modifier = Modifier.size(16.dp),
                                            )
                                            Text(
                                                text = "Checking ${toMember.displayName}'s $selectedMethodLabel QR...",
                                                fontSize = 12.sp,
                                                color = hk.inkSecondary,
                                            )
                                        }
                                    }
                                    activeReceiverQrModel != null -> {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                modifier = Modifier.weight(1f),
                                            ) {
                                                val activeBankName = remember(receiverQrs, paymentMethod) {
                                                    if (paymentMethod.equals("BANK", ignoreCase = true)) {
                                                        receiverQrs.firstOrNull { it.method.equals("BANK", ignoreCase = true) }?.bankName
                                                    } else null
                                                }
                                                PaymentMethodLogo(
                                                    method = paymentMethod,
                                                    bankName = activeBankName,
                                                    size = 20.dp,
                                                )
                                                Column(Modifier.weight(1f)) {
                                                    Text(
                                                        text = "Pay ${toMember.displayName} via $selectedMethodLabel",
                                                        fontSize = 12.5.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        color = hk.inkPrimary,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                    )
                                                    if (!activeBankName.isNullOrBlank()) {
                                                        Text(
                                                            text = activeBankName,
                                                            fontSize = 11.sp,
                                                            fontWeight = FontWeight.SemiBold,
                                                            color = hk.settledText,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis,
                                                        )
                                                    }
                                                }
                                            }
                                            Text(
                                                text = "Tap to zoom",
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = hk.settledText,
                                            )
                                        }

                                        Box(
                                            contentAlignment = Alignment.Center,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(14.dp))
                                                .background(Color.White)
                                                .border(1.dp, hk.border.copy(alpha = 0.6f), RoundedCornerShape(14.dp))
                                                .clickable { fullQrPreviewOpen = true }
                                                .padding(12.dp),
                                        ) {
                                            AsyncImage(
                                                model = activeReceiverQrModel,
                                                contentDescription = "${toMember.displayName} $selectedMethodLabel QR",
                                                contentScale = ContentScale.Fit,
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .heightIn(min = 160.dp, max = 210.dp),
                                            )
                                        }

                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        ) {
                                            OutlinedButton(
                                                onClick = { fullQrPreviewOpen = true },
                                                shape = RoundedCornerShape(10.dp),
                                                border = BorderStroke(1.dp, hk.border),
                                                colors = ButtonDefaults.outlinedButtonColors(
                                                    containerColor = hk.card,
                                                    contentColor = hk.inkPrimary,
                                                ),
                                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                                                modifier = Modifier.weight(1f),
                                            ) {
                                                Icon(
                                                    Icons.Rounded.QrCode2,
                                                    contentDescription = null,
                                                    tint = hk.settledText,
                                                    modifier = Modifier.size(16.dp),
                                                )
                                                Spacer(Modifier.width(5.dp))
                                                Text("View Full QR", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                            }
                                            Button(
                                                enabled = !downloadingQr,
                                                onClick = { triggerDownloadReceiverQr() },
                                                shape = RoundedCornerShape(10.dp),
                                                colors = ButtonDefaults.buttonColors(
                                                    containerColor = hk.settled,
                                                    contentColor = Color.White,
                                                ),
                                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                                                modifier = Modifier.weight(1f),
                                            ) {
                                                if (downloadingQr) {
                                                    CircularProgressIndicator(
                                                        color = Color.White,
                                                        strokeWidth = 2.dp,
                                                        modifier = Modifier.size(15.dp),
                                                    )
                                                    Spacer(Modifier.width(6.dp))
                                                    Text("Saving...", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                                } else {
                                                    Icon(
                                                        Icons.Rounded.Download,
                                                        contentDescription = null,
                                                        modifier = Modifier.size(16.dp),
                                                    )
                                                    Spacer(Modifier.width(5.dp))
                                                    Text("Download QR", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                                }
                                            }
                                        }
                                    }
                                    receiverQrs.isNotEmpty() -> {
                                        Text(
                                            text = "${toMember.displayName} hasn't uploaded a $selectedMethodLabel QR yet. Available QRs:",
                                            fontSize = 12.sp,
                                            color = hk.inkSecondary,
                                        )
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .horizontalScroll(rememberScrollState()),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        ) {
                                            receiverQrs.forEach { qr ->
                                                val methodId = qr.method.uppercase()
                                                val label = PAYMENT_METHOD_OPTIONS.firstOrNull { it.id == methodId }?.label ?: methodId
                                                Surface(
                                                    onClick = { paymentMethod = methodId },
                                                    color = hk.card,
                                                    shape = RoundedCornerShape(10.dp),
                                                    modifier = Modifier.border(1.dp, hk.border, RoundedCornerShape(10.dp)),
                                                ) {
                                                    Row(
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                                    ) {
                                                        PaymentMethodLogo(
                                                            method = methodId,
                                                            bankName = qr.bankName,
                                                            size = 18.dp,
                                                        )
                                                        Text(
                                                            text = if (methodId == "BANK" && !qr.bankName.isNullOrBlank()) qr.bankName else label,
                                                            fontSize = 12.sp,
                                                            fontWeight = FontWeight.Bold,
                                                            color = hk.inkPrimary,
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                    else -> {
                                        Text(
                                            text = "${toMember.displayName} hasn't uploaded a payment QR yet.",
                                            fontSize = 12.sp,
                                            color = hk.inkMuted,
                                        )
                                    }
                                }
                            }
                        }
                    }

                    OutlinedTextField(
                        value = note,
                        onValueChange = { note = it },
                        label = { Text("Note (optional)") },
                        placeholder = { Text("Reference number or note") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )

                    // Optional Payment Screenshot Proof (no cropper, silently compressed before upload)
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "Payment Screenshot (optional)",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = hk.inkSecondary,
                        )
                        if (proofImageUri != null) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(hk.cardAlt)
                                    .border(1.dp, hk.border, RoundedCornerShape(12.dp))
                                    .padding(10.dp),
                            ) {
                                AsyncImage(
                                    model = proofImageUri,
                                    contentDescription = "Selected payment screenshot",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .size(54.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(Color.White)
                                        .border(1.dp, hk.border.copy(alpha = 0.6f), RoundedCornerShape(10.dp)),
                                )
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        text = "Screenshot attached",
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = hk.inkPrimary,
                                    )
                                    Text(
                                        text = "Receiver can inspect this proof before confirming.",
                                        fontSize = 11.sp,
                                        color = hk.inkSecondary,
                                    )
                                }
                                IconButton(
                                    enabled = !submitting,
                                    onClick = { proofImageUri = null },
                                ) {
                                    Icon(
                                        Icons.Rounded.DeleteOutline,
                                        contentDescription = "Remove screenshot",
                                        tint = hk.crimsonText,
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                            }
                        } else {
                            OutlinedButton(
                                enabled = !submitting,
                                onClick = {
                                    proofPicker.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                    )
                                },
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, hk.border),
                                colors = ButtonDefaults.outlinedButtonColors(
                                    containerColor = hk.cardAlt,
                                    contentColor = hk.inkPrimary,
                                ),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Icon(
                                    Icons.Rounded.AddPhotoAlternate,
                                    contentDescription = null,
                                    tint = hk.settledText,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = "Attach Payment Screenshot",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                        }
                    }

                    if (isMarkReceived) {
                        Surface(color = hk.settledSoft, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                            Text(
                                "Since you are the receiver, confirming this clears ${fromMember?.displayName ?: "their"} balance immediately and generates a verified receipt.",
                                color = hk.settledText,
                                fontSize = 12.sp,
                                modifier = Modifier.padding(12.dp),
                            )
                        }
                    } else if (!autoConfirm) {
                        Surface(color = hk.brassSoft, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                            Text(
                                "${toMember?.displayName ?: "Receiver"} will be notified to tap Confirm Received before balances clear.",
                                color = hk.brassText,
                                fontSize = 12.sp,
                                modifier = Modifier.padding(12.dp),
                            )
                        }
                    }
                }

                HorizontalDivider(color = hk.border.copy(alpha = 0.6f))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(hk.cardAlt)
                        .padding(start = 18.dp, end = 18.dp, top = 14.dp, bottom = 18.dp),
                    horizontalArrangement = Arrangement.End,
                ) {
                    TextButton(enabled = !submitting, onClick = onDismiss) {
                        Text("Cancel", color = hk.inkSecondary)
                    }
                    Spacer(Modifier.width(8.dp))
                    Button(
                        enabled = !submitting && fromId.isNotBlank() && toId.isNotBlank() && fromId != toId,
                        colors = ButtonDefaults.buttonColors(containerColor = hk.settled, contentColor = Color.White),
                        shape = RoundedCornerShape(12.dp),
                        onClick = {
                            val minor = runCatching { CurrencyFormatter.toMinorUnits(amountStr, currencyCode) }.getOrDefault(0L)
                            if (minor <= 0L) {
                                error = "Enter a valid positive amount"
                                return@Button
                            }
                            submitting = true
                            error = null
                            scope.launch {
                                try {
                                    val res = api.createSettlement(
                                        groupId,
                                        ApiClient.SettlementWriteReq(
                                            fromMemberId = fromId,
                                            toMemberId = toId,
                                            amount = minor,
                                            paymentMethod = paymentMethod,
                                            note = note.trim(),
                                        ),
                                    )
                                    var finalSettlement = res.settlement
                                    val selectedProof = proofImageUri
                                    if (selectedProof != null) {
                                        uploadingProof = true
                                        runCatching {
                                            val compressed = CoverImageCompressor.compressPaymentProofUri(context, selectedProof)
                                            if (compressed != null) {
                                                val uploaded = api.uploadSettlementProof(
                                                    groupId = groupId,
                                                    settlementId = res.settlement.id,
                                                    bytes = compressed.bytes,
                                                    contentType = compressed.mimeType,
                                                )
                                                finalSettlement = res.settlement.copy(proofUrl = uploaded.proofUrl)
                                                api.resolveAssetUrl(uploaded.proofUrl)?.let { url ->
                                                    val proof = PaymentProof(url, myMemberId)
                                                    cacheStore.paymentProofs.load(proof.key, refresh = true) { compressed.bytes }
                                                }
                                            }
                                        }
                                        uploadingProof = false
                                    }
                                    onSettled(finalSettlement)
                                } catch (e: Exception) {
                                    error = e.message ?: "Failed to record settlement"
                                } finally {
                                    uploadingProof = false
                                    submitting = false
                                }
                            }
                        },
                    ) {
                        if (submitting) {
                            CircularProgressIndicator(
                                color = Color.White,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(15.dp),
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                if (uploadingProof) "Uploading screenshot..." else "Saving...",
                                fontWeight = FontWeight.Bold,
                            )
                        } else {
                            Text(
                                if (isMarkReceived) "Confirm Received" else "Record Payment",
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                }
            }
        }
        }
    }

    // Full-Screen White-Backed Receiver QR Zoom Dialog (works online & offline)
    if (fullQrPreviewOpen && activeReceiverQrModel != null && toMember != null) {
        Dialog(
            onDismissRequest = { fullQrPreviewOpen = false },
            properties = DialogProperties(usePlatformDefaultWidth = false),
        ) {
            Surface(
                color = hk.card,
                shape = RoundedCornerShape(24.dp),
                modifier = Modifier
                    .fillMaxWidth(0.92f)
                    .widthIn(max = 390.dp)
                    .border(1.dp, hk.border, RoundedCornerShape(24.dp)),
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(hk.cardAlt)
                            .padding(horizontal = 18.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        val fullPreviewBankName = remember(receiverQrs, paymentMethod) {
                            if (paymentMethod.equals("BANK", ignoreCase = true)) {
                                receiverQrs.firstOrNull { it.method.equals("BANK", ignoreCase = true) }?.bankName
                            } else null
                        }
                        PaymentMethodLogo(
                            method = paymentMethod,
                            bankName = fullPreviewBankName,
                            size = 24.dp,
                        )
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = "${toMember.displayName}'s $selectedMethodLabel QR",
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 15.sp,
                                color = hk.inkPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = fullPreviewBankName?.takeIf { it.isNotBlank() }
                                    ?: "Scan or save to Gallery to pay",
                                fontSize = 11.5.sp,
                                color = if (!fullPreviewBankName.isNullOrBlank()) hk.settledText else hk.inkSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    HorizontalDivider(color = hk.border.copy(alpha = 0.6f))
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(18.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(Color.White)
                            .border(1.dp, hk.border.copy(alpha = 0.5f), RoundedCornerShape(16.dp))
                            .padding(14.dp),
                    ) {
                        AsyncImage(
                            model = activeReceiverQrModel,
                            contentDescription = "${toMember.displayName} full QR",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 240.dp, max = 380.dp),
                        )
                    }
                    HorizontalDivider(color = hk.border.copy(alpha = 0.6f))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(hk.cardAlt)
                            .padding(start = 18.dp, end = 18.dp, top = 14.dp, bottom = 18.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        OutlinedButton(
                            onClick = { fullQrPreviewOpen = false },
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, hk.border),
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = hk.card,
                                contentColor = hk.inkSecondary,
                            ),
                            modifier = Modifier.weight(1f),
                        ) {
                            Text("Close", fontWeight = FontWeight.Bold)
                        }
                        Button(
                            enabled = !downloadingQr,
                            onClick = { triggerDownloadReceiverQr() },
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = hk.settled,
                                contentColor = Color.White,
                            ),
                            modifier = Modifier.weight(1.3f),
                        ) {
                            if (downloadingQr) {
                                CircularProgressIndicator(
                                    color = Color.White,
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(Modifier.width(8.dp))
                                Text("Saving...", fontWeight = FontWeight.Bold)
                            } else {
                                Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(17.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Download QR", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun InviteDialog(
    api: ApiClient,
    groupId: String,
    groupName: String,
    initialInviteCode: String?,
    onDismiss: () -> Unit,
    onChanged: () -> Unit,
) {
    val hk = LocalHisaabColors.current
    val toast = LocalToastController.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var inviteCode by remember { mutableStateOf(initialInviteCode ?: "") }
    var resetting by remember { mutableStateOf(false) }
    var confirmResetOpen by remember { mutableStateOf(false) }
    var copied by remember { mutableStateOf(false) }

    var friendName by remember { mutableStateOf("") }
    var friendEmail by remember { mutableStateOf("") }
    var adding by remember { mutableStateOf(false) }
    var statusMsg by remember { mutableStateOf<String?>(null) }

    val inviteUrl = if (inviteCode.isNotBlank()) "${BuildConfig.WEB_APP_ORIGIN}/join/$inviteCode" else ""
    val qrBitmap = remember(inviteUrl) { if (inviteUrl.isNotBlank()) generateQrBitmap(inviteUrl, 420) else null }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .widthIn(max = 460.dp)
                .fillMaxWidth(0.94f)
                .imePadding(),
        ) {
            val compact = maxHeight < 530.dp
            Surface(
                color = hk.card,
                shape = RoundedCornerShape(24.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = maxHeight * (if (compact) 0.96f else 0.88f))
                    .border(1.dp, hk.border, RoundedCornerShape(24.dp)),
            ) {
            Column {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(hk.cardAlt)
                        .padding(horizontal = 18.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.Start,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Invite to $groupName", fontWeight = FontWeight.ExtraBold, fontSize = 16.sp, color = hk.inkPrimary)
                }
                HorizontalDivider(color = hk.border.copy(alpha = 0.6f))

                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState())
                        .padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    if (qrBitmap != null) {
                        Surface(
                            color = Color.White,
                            shape = RoundedCornerShape(16.dp),
                            shadowElevation = 2.dp,
                            modifier = Modifier.size(180.dp).border(1.dp, hk.border, RoundedCornerShape(16.dp)),
                        ) {
                            Image(
                                bitmap = qrBitmap.asImageBitmap(),
                                contentDescription = "Group Invite QR",
                                modifier = Modifier.fillMaxSize().padding(10.dp),
                            )
                        }
                    }

                    if (inviteCode.isNotBlank()) {
                        Text(
                            inviteCode,
                            fontFamily = JetBrainsMonoFamily,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 26.sp,
                            letterSpacing = 4.sp,
                            color = hk.crimsonText,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = {
                                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                    cm.setPrimaryClip(ClipData.newPlainText("Hisaab Kitaab Invite", inviteUrl))
                                    copied = true
                                    toast.show("Invite link copied!", "Share it with your friends to join.", ToastKind.SUCCESS)
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = hk.crimsonDark, contentColor = Color.White),
                                shape = RoundedCornerShape(10.dp),
                            ) {
                                Icon(Icons.Rounded.ContentCopy, null, modifier = Modifier.size(HisaabSizes.iconButton))
                                Spacer(Modifier.width(6.dp))
                                Text(if (copied) "Copied!" else "Copy Link", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            }
                            OutlinedButton(
                                enabled = !resetting,
                                onClick = { confirmResetOpen = true },
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, hk.border),
                                colors = ButtonDefaults.outlinedButtonColors(
                                    containerColor = hk.cardAlt,
                                    contentColor = hk.inkPrimary,
                                ),
                            ) {
                                Icon(Icons.Rounded.Refresh, null, tint = hk.inkPrimary, modifier = Modifier.size(HisaabSizes.iconButton))
                                Spacer(Modifier.width(4.dp))
                                Text(if (resetting) "Resetting..." else "Reset Code", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = hk.inkPrimary)
                            }
                        }
                    }

                    HorizontalDivider(color = hk.border.copy(alpha = 0.6f))

                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text("Add Friend Directly or as Guest", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = hk.inkPrimary)
                        OutlinedTextField(
                            value = friendName,
                            onValueChange = { friendName = it },
                            label = { Text("Friend's Name") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        OutlinedTextField(
                            value = friendEmail,
                            onValueChange = { friendEmail = it },
                            label = { Text("Email (optional)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        if (statusMsg != null) {
                            Text(statusMsg!!, fontSize = 12.sp, color = hk.settledText, fontWeight = FontWeight.SemiBold)
                        }
                        Button(
                            enabled = !adding && friendName.isNotBlank(),
                            colors = ButtonDefaults.buttonColors(containerColor = hk.crimson, contentColor = Color.White),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth(),
                            onClick = {
                                adding = true
                                statusMsg = null
                                scope.launch {
                                    try {
                                        api.addMember(groupId, friendName.trim(), friendEmail.trim().ifBlank { null })
                                        statusMsg = "Added ${friendName.trim()} to $groupName!"
                                        friendName = ""
                                        friendEmail = ""
                                        onChanged()
                                    } catch (e: Exception) {
                                        statusMsg = e.message ?: "Failed to add member"
                                    } finally {
                                        adding = false
                                    }
                                }
                            },
                        ) {
                            Text(if (adding) "Adding..." else "Add Member to Group", fontWeight = FontWeight.Bold)
                        }
                    }
                }

                HorizontalDivider(color = hk.border.copy(alpha = 0.6f))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(hk.cardAlt)
                        .padding(start = 18.dp, end = 18.dp, top = 14.dp, bottom = 18.dp),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(onClick = onDismiss) {
                        Text("Close", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = hk.inkSecondary)
                    }
                }
            }
        }
        }
    }

    if (confirmResetOpen) {
        AlertDialog(
            onDismissRequest = { if (!resetting) confirmResetOpen = false },
            containerColor = hk.card,
            title = {
                Text(
                    text = "Reset invite code?",
                    fontWeight = FontWeight.Bold,
                    color = hk.inkPrimary,
                )
            },
            text = {
                Text(
                    text = "Are you sure you want to generate a new invite code? Current code $inviteCode and any previously shared invite link or QR code will stop working immediately.",
                    fontSize = 13.sp,
                    lineHeight = 19.sp,
                    color = hk.inkSecondary,
                )
            },
            confirmButton = {
                Button(
                    enabled = !resetting,
                    colors = ButtonDefaults.buttonColors(containerColor = hk.crimson, contentColor = Color.White),
                    shape = RoundedCornerShape(10.dp),
                    onClick = {
                        resetting = true
                        scope.launch {
                            try {
                                val res = api.resetInvite(groupId)
                                inviteCode = res.invite.code
                                copied = false
                                statusMsg = "New invite code generated. Old links were revoked."
                                toast.show("Invite code reset", "Previous invite links have been revoked.", ToastKind.INFO)
                                onChanged()
                            } catch (e: Exception) {
                                statusMsg = e.message ?: "Failed to reset invite code"
                            } finally {
                                resetting = false
                                confirmResetOpen = false
                            }
                        }
                    },
                ) {
                    Text(if (resetting) "Resetting..." else "Reset Code", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(
                    enabled = !resetting,
                    onClick = { confirmResetOpen = false },
                ) {
                    Text("Cancel", color = hk.inkSecondary, fontWeight = FontWeight.SemiBold)
                }
            },
        )
    }
}

@Composable
fun PaymentReceiptDialog(
    api: ApiClient,
    myMemberId: String,
    settlement: SettlementDto,
    groupName: String,
    currencyCode: String,
    fromMember: GroupMemberDto?,
    toMember: GroupMemberDto?,
    confirmedByMember: GroupMemberDto?,
    onDismiss: () -> Unit,
) {
    val hk = LocalHisaabColors.current
    val toast = LocalToastController.current
    val calendarSystem = LocalCalendarSystem.current
    val context = LocalContext.current
    var copied by remember { mutableStateOf(false) }
    var proofZoomOpen by remember { mutableStateOf(false) }
    val resolvedProofUrl = remember(settlement.proofUrl) { api.resolveAssetUrl(settlement.proofUrl) }

    val receiptRef = "HK-${settlement.id.replace("-", "").take(8).uppercase()}"
    val formattedAmount = CurrencyFormatter.format(settlement.amount, currencyCode)
    val methodLabel = formatPaymentMethodLabel(settlement.paymentMethod)
    val senderName = fromMember?.displayName ?: "Member"
    val receiverName = toMember?.displayName ?: "Member"
    val confirmerName = confirmedByMember?.displayName ?: receiverName
    val timestamp = NepaliDateConverter.formatDateTime(settlement.confirmedAt ?: settlement.createdAt, calendarSystem)

    val shareText = buildString {
        appendLine("Hisaab Kitaab Payment Receipt")
        appendLine("Receipt ID: $receiptRef")
        appendLine("Status: Payment Received (Confirmed)")
        appendLine("Amount: $formattedAmount")
        appendLine("Paid By: $senderName")
        appendLine("Received By: $receiverName")
        appendLine("Method: $methodLabel")
        appendLine("Group: $groupName")
        appendLine("Confirmed At: $timestamp")
        if (settlement.note.isNotBlank()) appendLine("Note: ${settlement.note}")
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .widthIn(max = 460.dp)
                .fillMaxWidth(0.94f),
        ) {
            val compact = maxHeight < 530.dp
            Surface(
                color = hk.card,
                shape = RoundedCornerShape(26.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = maxHeight * (if (compact) 0.96f else 0.88f))
                    .border(1.dp, hk.border, RoundedCornerShape(26.dp)),
            ) {
            Column {
                // Emerald Verified Receipt Header (compact so details + screenshot stay visible immediately)
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.linearGradient(
                                listOf(Color(0xFF0E7A55), Color(0xFF0B6E4C), Color(0xFF06422D))
                            )
                        )
                        .padding(horizontal = 18.dp, vertical = 14.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column {
                            Text("PAYMENT RECEIPT", color = Color(0xFFA7F3D0), fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                            Text(receiptRef, color = Color.White.copy(alpha = 0.9f), fontFamily = JetBrainsMonoFamily, fontSize = 12.sp)
                        }
                    }

                    Spacer(Modifier.height(6.dp))

                    Surface(
                        color = Color.White.copy(alpha = 0.16f),
                        shape = RoundedCornerShape(999.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                        ) {
                            Icon(Icons.Rounded.CheckCircle, null, tint = Color(0xFF6EE7B7), modifier = Modifier.size(HisaabSizes.iconInline))
                            Text("Payment Received & Confirmed", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    }

                    Spacer(Modifier.height(6.dp))
                    Text(
                        formattedAmount,
                        color = Color.White,
                        fontFamily = JetBrainsMonoFamily,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 30.sp,
                    )
                }

                // Sender -> Receiver Profile Transfer Card + Metadata + Payment Screenshot
                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(hk.cardAlt)
                            .border(1.dp, hk.border, RoundedCornerShape(16.dp))
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            MemberAvatar(name = senderName, avatarUrl = fromMember?.avatarUrl, size = 42.dp)
                            Column(Modifier.weight(1f)) {
                                Text("PAID BY (SENDER)", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = hk.inkMuted)
                                Text(senderName, fontWeight = FontWeight.ExtraBold, fontSize = 14.sp, color = hk.inkPrimary)
                                if (!fromMember?.inviteEmail.isNullOrBlank()) {
                                    Text(fromMember!!.inviteEmail!!, fontSize = 11.sp, color = hk.inkMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            HorizontalDivider(Modifier.weight(1f), color = hk.border)
                            PaymentMethodBadge(settlement.paymentMethod)
                            HorizontalDivider(Modifier.weight(1f), color = hk.border)
                        }

                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            MemberAvatar(
                                name = receiverName,
                                avatarUrl = toMember?.avatarUrl,
                                size = 42.dp,
                                ringColor = hk.settled,
                            )
                            Column(Modifier.weight(1f)) {
                                Text("RECEIVED BY (RECEIVER)", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = hk.settledText)
                                Text(receiverName, fontWeight = FontWeight.ExtraBold, fontSize = 14.sp, color = hk.inkPrimary)
                                if (!toMember?.inviteEmail.isNullOrBlank()) {
                                    Text(toMember!!.inviteEmail!!, fontSize = 11.sp, color = hk.inkMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                            Surface(color = hk.settledSoft, shape = RoundedCornerShape(999.dp)) {
                                Text("Verified", color = hk.settledText, fontSize = 10.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp))
                            }
                        }
                    }

                    // Metadata & Payment Proof Card
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .border(1.dp, hk.border.copy(alpha = 0.7f), RoundedCornerShape(14.dp))
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        ReceiptRow("Group", groupName)
                        ReceiptRow("Payment Method", methodLabel)
                        ReceiptRow("Confirmed At", timestamp)
                        ReceiptRow("Confirmed By", confirmerName)
                        if (settlement.note.isNotBlank()) {
                            ReceiptRow("Note", "\"${settlement.note}\"")
                        }
                        if (!resolvedProofUrl.isNullOrBlank()) {
                            HorizontalDivider(
                                color = hk.border.copy(alpha = 0.55f),
                                modifier = Modifier.padding(vertical = 2.dp),
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text("Payment Proof", fontSize = 12.sp, color = hk.inkMuted)
                                Surface(
                                    onClick = { proofZoomOpen = true },
                                    color = hk.settledSoft,
                                    shape = RoundedCornerShape(999.dp),
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
                                    ) {
                                        Icon(
                                            Icons.Rounded.Image,
                                            contentDescription = null,
                                            tint = hk.settledText,
                                            modifier = Modifier.size(13.dp),
                                        )
                                        Text(
                                            text = "Tap to zoom",
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = hk.settledText,
                                        )
                                    }
                                }
                            }
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(hk.cardAlt)
                                    .border(1.dp, hk.border.copy(alpha = 0.6f), RoundedCornerShape(12.dp))
                                    .clickable { proofZoomOpen = true }
                                    .padding(6.dp),
                            ) {
                                PaymentProofImage(
                                    proofUrl = resolvedProofUrl,
                                    myMemberId = myMemberId,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 120.dp, max = 190.dp),
                                )
                            }
                        }
                    }
                }

                // Footer actions
                HorizontalDivider(color = hk.border.copy(alpha = 0.6f))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(hk.cardAlt)
                        .padding(start = 18.dp, end = 18.dp, top = 14.dp, bottom = 18.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = {
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                cm.setPrimaryClip(ClipData.newPlainText("Payment Receipt", shareText))
                                copied = true
                                toast.show("Receipt copied!", "Ready to paste in WhatsApp or Viber.", ToastKind.SUCCESS)
                            },
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, hk.border),
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = hk.card,
                                contentColor = hk.inkPrimary,
                            ),
                        ) {
                            Text(if (copied) "Copied" else "Copy", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = hk.inkPrimary)
                        }
                        OutlinedButton(
                            onClick = {
                                val intent = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_TEXT, shareText)
                                }
                                context.startActivity(Intent.createChooser(intent, "Share Payment Receipt"))
                            },
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, hk.border),
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = hk.card,
                                contentColor = hk.inkPrimary,
                            ),
                        ) {
                            Icon(Icons.Rounded.Share, null, tint = hk.inkPrimary, modifier = Modifier.size(HisaabSizes.iconButton))
                            Spacer(Modifier.width(4.dp))
                            Text("Share", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = hk.inkPrimary)
                        }
                    }

                    Button(
                        onClick = onDismiss,
                        colors = ButtonDefaults.buttonColors(containerColor = hk.settled, contentColor = Color.White),
                        shape = RoundedCornerShape(10.dp),
                    ) {
                        Text("Done", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
        }
    }

    if (proofZoomOpen && !resolvedProofUrl.isNullOrBlank()) {
        PaymentProofViewerDialog(
            proofUrl = resolvedProofUrl,
            myMemberId = myMemberId,
            onDismiss = { proofZoomOpen = false },
        )
    }
}

@Composable
fun PaymentProofViewerDialog(
    proofUrl: String,
    myMemberId: String,
    onDismiss: () -> Unit,
) {
    val hk = LocalHisaabColors.current
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            color = hk.card,
            shape = RoundedCornerShape(24.dp),
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .widthIn(max = 400.dp)
                .border(1.dp, hk.border, RoundedCornerShape(24.dp)),
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(hk.cardAlt)
                        .padding(horizontal = 18.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        Icons.Rounded.Image,
                        contentDescription = null,
                        tint = hk.settledText,
                        modifier = Modifier.size(20.dp),
                    )
                    Text(
                        text = "Payment Screenshot",
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 16.sp,
                        color = hk.inkPrimary,
                    )
                }
                HorizontalDivider(color = hk.border.copy(alpha = 0.6f))
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(hk.cardAlt)
                        .border(1.dp, hk.border.copy(alpha = 0.5f), RoundedCornerShape(16.dp))
                        .padding(8.dp),
                ) {
                    PaymentProofImage(
                        proofUrl = proofUrl,
                        myMemberId = myMemberId,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 220.dp, max = 440.dp),
                    )
                }
                HorizontalDivider(color = hk.border.copy(alpha = 0.6f))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(hk.cardAlt)
                        .padding(start = 18.dp, end = 18.dp, top = 14.dp, bottom = 18.dp),
                    horizontalArrangement = Arrangement.End,
                ) {
                    Button(
                        onClick = onDismiss,
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = hk.crimson,
                            contentColor = Color.White,
                        ),
                    ) {
                        Text("Close", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
private fun PaymentProofImage(proofUrl: String, myMemberId: String, modifier: Modifier) {
    val hk = LocalHisaabColors.current
    val context = LocalContext.current
    val app = context.applicationContext as HisaabKitaabApp
    val cache = app.cacheStore.paymentProofs
    val proof = remember(proofUrl, myMemberId) { PaymentProof(proofUrl, myMemberId) }
    var attempt by remember(proof.key) { mutableIntStateOf(0) }
    key(proof.key, attempt) {
        var bytes by remember { mutableStateOf(if (attempt == 0) cache.peek(proof.key) else null) }
        var ready by remember { mutableStateOf(false) }
        var failed by remember { mutableStateOf(false) }
        LaunchedEffect(proof.url) {
            if (bytes != null) return@LaunchedEffect
            failed = false
            try {
                bytes = cache.load(proof.key, refresh = attempt > 0) {
                    proof.download(app.apiClient.imageHttpClient)
                }
                failed = bytes == null
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                failed = true
            }
        }
        Box(modifier = modifier, contentAlignment = Alignment.Center) {
            bytes?.let { image ->
                val request = remember(image) {
                    ImageRequest.Builder(context)
                        .data(image)
                        .memoryCacheKey(proof.key)
                        .diskCachePolicy(CachePolicy.DISABLED) // Only persist the encrypted bytes.
                        .size(CoverImageCompressor.PROOF_PRIMARY_MAX_EDGE)
                        .build()
                }
                AsyncImage(
                    model = request,
                    contentDescription = "Payment screenshot",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxWidth(),
                    onSuccess = { ready = true },
                    onError = { failed = true },
                )
            }
            if (failed) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("Couldn’t load screenshot", color = hk.inkSecondary, fontSize = 13.sp)
                    TextButton(onClick = { attempt++ }) {
                        Text("Retry", color = hk.settledText, fontWeight = FontWeight.Bold)
                    }
                }
            } else if (!ready) {
                CircularProgressIndicator(
                    modifier = Modifier.size(30.dp),
                    strokeWidth = 3.dp,
                    color = hk.settledText,
                )
            }
        }
    }
}

@Composable
private fun ReceiptRow(label: String, value: String) {
    val hk = LocalHisaabColors.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(label, fontSize = 12.sp, color = hk.inkMuted)
        Text(value, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = hk.inkPrimary)
    }
}

@Composable
fun ExpenseDetailDialog(
    expense: ExpenseDto,
    currencyCode: String,
    memberMap: Map<String, GroupMemberDto>,
    myMemberId: String,
    canEdit: Boolean,
    canDelete: Boolean,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
) {
    val hk = LocalHisaabColors.current
    val calendarSystem = LocalCalendarSystem.current
    val cat = getExpenseCategoryUi(expense.category)
    val creator = memberMap[expense.createdByMemberId]
    val paidByMap = remember(expense.payers) { expense.payers.associate { it.memberId to it.amountPaid } }
    val splitTypeLabel = when (expense.splitType.uppercase()) {
        "EQUAL" -> "Equal split"
        "EXACT" -> "Exact amounts"
        "PERCENT" -> "By percentage"
        "SHARES" -> "By shares"
        else -> expense.splitType
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .widthIn(max = 460.dp)
                .fillMaxWidth(0.94f),
        ) {
            val compact = maxHeight < 530.dp
            Surface(
                color = hk.card,
                shape = RoundedCornerShape(24.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = maxHeight * (if (compact) 0.96f else 0.88f))
                    .border(1.dp, hk.border, RoundedCornerShape(24.dp)),
            ) {
            Column {
                // Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(hk.cardAlt)
                        .padding(horizontal = 18.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        ExpenseCategoryTile(expense.category)
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = expense.title,
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 17.sp,
                                color = hk.inkPrimary,
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.padding(top = 3.dp),
                            ) {
                                Surface(
                                    color = if (hk.isDark) cat.darkBg else cat.lightBg,
                                    shape = RoundedCornerShape(999.dp),
                                ) {
                                    Text(
                                        cat.label,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (hk.isDark) cat.darkTint else cat.lightTint,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                    )
                                }
                                Surface(
                                    color = hk.brassSoft,
                                    shape = RoundedCornerShape(999.dp),
                                ) {
                                    Text(
                                        splitTypeLabel,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = hk.brassText,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                    )
                                }
                            }
                        }
                    }
                }
                HorizontalDivider(color = hk.border.copy(alpha = 0.6f))

                // Scrollable Body
                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState())
                        .padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    // Total Amount Showcase
                    Surface(
                        color = hk.cardAlt,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, hk.border.copy(alpha = 0.65f), RoundedCornerShape(16.dp)),
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.padding(vertical = 14.dp, horizontal = 16.dp),
                        ) {
                            Text(
                                text = "TOTAL EXPENSE",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.ExtraBold,
                                letterSpacing = 1.sp,
                                color = hk.inkMuted,
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = CurrencyFormatter.format(expense.totalAmount, currencyCode),
                                fontFamily = JetBrainsMonoFamily,
                                fontSize = 26.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = hk.inkPrimary,
                            )
                        }
                    }

                    // Metadata & Notes
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .border(1.dp, hk.border.copy(alpha = 0.65f), RoundedCornerShape(14.dp))
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        ReceiptRow("Expense Date", NepaliDateConverter.formatDate(expense.expenseDate, calendarSystem))
                        ReceiptRow("Logged At", NepaliDateConverter.formatDateTime(expense.createdAt, calendarSystem))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("Added By", fontSize = 12.sp, color = hk.inkMuted)
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                MemberAvatar(
                                    name = creator?.displayName ?: "?",
                                    avatarUrl = creator?.avatarUrl,
                                    size = 20.dp,
                                )
                                Text(
                                    text = buildString {
                                        append(creator?.displayName ?: "Unknown")
                                        if (expense.createdByMemberId == myMemberId) append(" (You)")
                                    },
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = hk.inkPrimary,
                                )
                            }
                        }
                        if (expense.notes.isNotBlank()) {
                            HorizontalDivider(color = hk.border.copy(alpha = 0.45f))
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text("Notes", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = hk.inkMuted)
                                Text(expense.notes, fontSize = 13.sp, color = hk.inkPrimary)
                            }
                        }
                    }

                    // Paid By Breakdown (Emerald Highlight)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(hk.settledSoft)
                            .border(1.dp, hk.settled.copy(alpha = 0.4f), RoundedCornerShape(16.dp))
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = "PAID BY (${expense.payers.size})",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = 0.9.sp,
                            color = hk.settledText,
                        )
                        expense.payers.forEach { p ->
                            val payer = memberMap[p.memberId]
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(hk.card)
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                MemberAvatar(
                                    name = payer?.displayName ?: "?",
                                    avatarUrl = payer?.avatarUrl,
                                    size = 34.dp,
                                    ringColor = hk.settled,
                                )
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        text = buildString {
                                            append(payer?.displayName ?: "Unknown")
                                            if (p.memberId == myMemberId) append(" (You)")
                                        },
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.sp,
                                        color = hk.inkPrimary,
                                    )
                                    Text(
                                        text = "Paid upfront",
                                        fontSize = 11.sp,
                                        color = hk.settledText,
                                    )
                                }
                                Text(
                                    text = CurrencyFormatter.format(p.amountPaid, currencyCode),
                                    fontFamily = JetBrainsMonoFamily,
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 14.sp,
                                    color = hk.settledText,
                                )
                            }
                        }
                    }

                    // Shared Among Breakdown
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(hk.cardAlt)
                            .border(1.dp, hk.border.copy(alpha = 0.65f), RoundedCornerShape(16.dp))
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = "SHARED AMONG (${expense.splits.size})",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = 0.9.sp,
                            color = hk.inkMuted,
                        )
                        expense.splits.forEach { s ->
                            val participant = memberMap[s.memberId]
                            val paidAmt = paidByMap[s.memberId] ?: 0L
                            val netDelta = paidAmt - s.amountOwed
                            val shareHint = when {
                                expense.splitType.equals("PERCENT", true) && s.shareValue != null ->
                                    "${s.shareValue.toString().removeSuffix(".0")}% share"
                                expense.splitType.equals("SHARES", true) && s.shareValue != null ->
                                    "${s.shareValue.toString().removeSuffix(".0")} ${if (s.shareValue == 1.0) "share" else "shares"}"
                                paidAmt > 0L -> "Also paid"
                                else -> "Participant share"
                            }

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(hk.card)
                                    .border(
                                        1.dp,
                                        if (paidAmt > 0L) hk.settled.copy(alpha = 0.3f) else hk.border.copy(alpha = 0.45f),
                                        RoundedCornerShape(12.dp),
                                    )
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                MemberAvatar(
                                    name = participant?.displayName ?: "?",
                                    avatarUrl = participant?.avatarUrl,
                                    size = 34.dp,
                                    ringColor = if (paidAmt > 0L) hk.settled else null,
                                )
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        text = buildString {
                                            append(participant?.displayName ?: "Unknown")
                                            if (s.memberId == myMemberId) append(" (You)")
                                        },
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.sp,
                                        color = hk.inkPrimary,
                                    )
                                    Text(
                                        text = shareHint,
                                        fontSize = 11.sp,
                                        color = hk.inkMuted,
                                    )
                                }
                                Column(horizontalAlignment = Alignment.End) {
                                    Text(
                                        text = CurrencyFormatter.format(s.amountOwed, currencyCode),
                                        fontFamily = JetBrainsMonoFamily,
                                        fontWeight = FontWeight.ExtraBold,
                                        fontSize = 13.sp,
                                        color = hk.crimsonText,
                                    )
                                    if (paidAmt > 0L && netDelta != 0L) {
                                        Text(
                                            text = if (netDelta > 0L) {
                                                "Net +${CurrencyFormatter.format(netDelta, currencyCode)}"
                                            } else {
                                                "Net -${CurrencyFormatter.format(-netDelta, currencyCode)}"
                                            },
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = if (netDelta > 0L) hk.settledText else hk.crimsonText,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Footer Actions
                HorizontalDivider(color = hk.border.copy(alpha = 0.6f))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(hk.cardAlt)
                        .padding(start = 18.dp, end = 18.dp, top = 14.dp, bottom = 18.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (canEdit) {
                            OutlinedButton(
                                onClick = onEdit,
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, hk.border),
                                colors = ButtonDefaults.outlinedButtonColors(
                                    containerColor = hk.card,
                                    contentColor = hk.inkPrimary,
                                ),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            ) {
                                Icon(Icons.Rounded.Edit, null, tint = hk.settledText, modifier = Modifier.size(HisaabSizes.iconInline))
                                Spacer(Modifier.width(4.dp))
                                Text("Edit", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = hk.inkPrimary)
                            }
                        }
                        if (canDelete) {
                            OutlinedButton(
                                onClick = onDelete,
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, hk.crimson.copy(alpha = 0.6f)),
                                colors = ButtonDefaults.outlinedButtonColors(
                                    containerColor = hk.crimsonSoft,
                                    contentColor = hk.crimsonText,
                                ),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            ) {
                                Icon(Icons.Rounded.Delete, null, tint = hk.crimsonText, modifier = Modifier.size(HisaabSizes.iconInline))
                                Spacer(Modifier.width(4.dp))
                                Text("Delete", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = hk.crimsonText)
                            }
                        }
                    }
                    Button(
                        onClick = onDismiss,
                        colors = ButtonDefaults.buttonColors(containerColor = hk.crimson, contentColor = Color.White),
                        shape = RoundedCornerShape(10.dp),
                    ) {
                        Text("Close", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    }
                }
            }
        }
        }
    }
}

/**
 * Unified 3-month bounded Custom Date Range Picker supporting both Bikram Sambat (BS)
 * and Gregorian (AD) calendars seamlessly inside a single clean popup.
 */
@Composable
fun CustomDateRangePickerDialog(
    initialStartDate: LocalDate,
    initialEndDate: LocalDate,
    minDate: LocalDate,
    maxDate: LocalDate,
    calendarSystem: CalendarSystem,
    onDismiss: () -> Unit,
    onApply: (start: LocalDate, end: LocalDate) -> Unit,
) {
    val hk = LocalHisaabColors.current
    val isBs = calendarSystem == CalendarSystem.BS

    fun clampDate(d: LocalDate): LocalDate = when {
        d.isBefore(minDate) -> minDate
        d.isAfter(maxDate) -> maxDate
        else -> d
    }

    val initStart = clampDate(minOf(initialStartDate, initialEndDate))
    val initEnd = clampDate(maxOf(initialStartDate, initialEndDate))

    var startDate by remember(initStart, initEnd) { mutableStateOf(initStart) }
    var endDate by remember(initStart, initEnd) { mutableStateOf(initEnd) }
    var pickingEnd by remember { mutableStateOf(false) }

    val minBs = remember(minDate) { NepaliDateConverter.adToBs(minDate) ?: BsDate(NepaliDateConverter.MIN_BS_YEAR, 1, 1, "Baisakh") }
    val maxBs = remember(maxDate) { NepaliDateConverter.adToBs(maxDate) ?: BsDate(NepaliDateConverter.MAX_BS_YEAR, 12, 30, "Chaitra") }
    val initViewBs = remember(initEnd, maxBs) { NepaliDateConverter.adToBs(initEnd) ?: maxBs }

    var viewYear by remember(isBs, initEnd) {
        mutableIntStateOf(if (isBs) initViewBs.year else initEnd.year)
    }
    var viewMonth by remember(isBs, initEnd) {
        mutableIntStateOf(if (isBs) initViewBs.month else initEnd.monthValue)
    }

    val adMonthNames = remember {
        listOf(
            "January", "February", "March", "April", "May", "June",
            "July", "August", "September", "October", "November", "December",
        )
    }

    val monthTitle = remember(isBs, viewYear, viewMonth) {
        if (isBs) {
            "${NepaliDateConverter.bsMonthNames[(viewMonth - 1).coerceIn(0, 11)]} $viewYear BS"
        } else {
            "${adMonthNames[(viewMonth - 1).coerceIn(0, 11)]} $viewYear"
        }
    }

    val daysInMonth = remember(isBs, viewYear, viewMonth) {
        if (isBs) {
            NepaliDateConverter.daysInBsMonth(viewYear, viewMonth)
        } else {
            java.time.YearMonth.of(viewYear, viewMonth).lengthOfMonth()
        }
    }

    val startOffset = remember(isBs, viewYear, viewMonth) {
        val firstAd = if (isBs) {
            NepaliDateConverter.bsToAd(viewYear, viewMonth, 1)
        } else {
            LocalDate.of(viewYear, viewMonth, 1)
        }
        if (firstAd == null) 0 else firstAd.dayOfWeek.value % 7
    }

    val canPrev = remember(isBs, viewYear, viewMonth, minBs, minDate) {
        if (isBs) {
            viewYear > minBs.year || (viewYear == minBs.year && viewMonth > minBs.month)
        } else {
            viewYear > minDate.year || (viewYear == minDate.year && viewMonth > minDate.monthValue)
        }
    }

    val canNext = remember(isBs, viewYear, viewMonth, maxBs, maxDate) {
        if (isBs) {
            viewYear < maxBs.year || (viewYear == maxBs.year && viewMonth < maxBs.month)
        } else {
            viewYear < maxDate.year || (viewYear == maxDate.year && viewMonth < maxDate.monthValue)
        }
    }

    fun jumpCalendarTo(target: LocalDate) {
        if (isBs) {
            val bs = NepaliDateConverter.adToBs(target) ?: maxBs
            viewYear = bs.year
            viewMonth = bs.month
        } else {
            viewYear = target.year
            viewMonth = target.monthValue
        }
    }

    fun handleDayTap(tapped: LocalDate) {
        if (!pickingEnd) {
            startDate = tapped
            endDate = tapped
            pickingEnd = true
        } else {
            if (tapped.isBefore(startDate)) {
                endDate = startDate
                startDate = tapped
            } else {
                endDate = tapped
            }
            pickingEnd = false
        }
    }

    val thirtyDaysAgo = remember(maxDate, minDate) {
        clampDate(maxDate.minusDays(29))
    }

    val headerGradient = if (hk.isDark) {
        Brush.horizontalGradient(listOf(Color(0xFF8C1622), Color(0xFF630D17)))
    } else {
        Brush.horizontalGradient(listOf(hk.crimson, hk.crimsonDark))
    }
    val activeCardBg = if (hk.isDark) hk.card else Color.White
    val activeCardBorder = if (hk.isDark) Color(0xFFFF8A96).copy(alpha = 0.8f) else Color.White
    val activeLabelColor = if (hk.isDark) Color(0xFFFF8A96) else Color(0xFFA31826)
    val activeDateColor = if (hk.isDark) Color.White else Color(0xFF1A1412)
    val inactiveCardBg = if (hk.isDark) Color.Black.copy(alpha = 0.30f) else Color.White.copy(alpha = 0.18f)
    val rangeBandBg = if (hk.isDark) Color(0xFF5C1E27) else hk.crimsonSoft
    val inRangeTextColor = if (hk.isDark) Color(0xFFFFDDE1) else hk.crimsonText
    val endpointCircleBg = if (hk.isDark) Color(0xFFE5394A) else hk.crimson
    val saturdayTextColor = if (hk.isDark) Color(0xFFFF7A87) else hk.crimsonText

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            color = hk.card,
            shape = RoundedCornerShape(24.dp),
            tonalElevation = 8.dp,
            modifier = Modifier
                .fillMaxWidth(0.93f)
                .widthIn(max = 380.dp)
                .border(1.dp, hk.border, RoundedCornerShape(24.dp)),
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                // Header
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(headerGradient)
                        .padding(horizontal = 18.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "CUSTOM DATE RANGE",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = 0.9.sp,
                            color = Color.White.copy(alpha = 0.9f),
                        )
                        Text(
                            text = if (isBs) "Last 3 months · BS" else "Last 3 months · AD",
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White.copy(alpha = 0.92f),
                        )
                    }

                    // From -> To Interactive Endpoint Cards (high contrast in both Light & Dark modes)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Surface(
                            onClick = {
                                pickingEnd = false
                                jumpCalendarTo(startDate)
                            },
                            color = if (!pickingEnd) activeCardBg else inactiveCardBg,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(
                                width = if (!pickingEnd) 1.5.dp else 1.dp,
                                color = if (!pickingEnd) activeCardBorder else Color.White.copy(alpha = 0.28f),
                            ),
                            modifier = Modifier.weight(1f),
                        ) {
                            Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
                                Text(
                                    text = "FROM",
                                    fontSize = 9.5.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    letterSpacing = 0.7.sp,
                                    color = if (!pickingEnd) activeLabelColor else Color.White.copy(alpha = 0.85f),
                                )
                                Text(
                                    text = NepaliDateConverter.formatLocalDate(startDate, calendarSystem),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = if (!pickingEnd) activeDateColor else Color.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }

                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                            contentDescription = null,
                            tint = Color.White.copy(alpha = 0.9f),
                            modifier = Modifier.size(16.dp),
                        )

                        Surface(
                            onClick = {
                                pickingEnd = true
                                jumpCalendarTo(endDate)
                            },
                            color = if (pickingEnd) activeCardBg else inactiveCardBg,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(
                                width = if (pickingEnd) 1.5.dp else 1.dp,
                                color = if (pickingEnd) activeCardBorder else Color.White.copy(alpha = 0.28f),
                            ),
                            modifier = Modifier.weight(1f),
                        ) {
                            Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
                                Text(
                                    text = "TO",
                                    fontSize = 9.5.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    letterSpacing = 0.7.sp,
                                    color = if (pickingEnd) activeLabelColor else Color.White.copy(alpha = 0.85f),
                                )
                                Text(
                                    text = NepaliDateConverter.formatLocalDate(endDate, calendarSystem),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = if (pickingEnd) activeDateColor else Color.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }

                // Quick Range Shortcuts (30d / 3 Months)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(hk.cardAlt)
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val is30d = startDate == thirtyDaysAgo && endDate == maxDate
                    val is3m = startDate == minDate && endDate == maxDate

                    Surface(
                        onClick = {
                            startDate = thirtyDaysAgo
                            endDate = maxDate
                            pickingEnd = false
                            jumpCalendarTo(maxDate)
                        },
                        color = if (is30d) hk.crimsonSoft else hk.card,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .border(
                                1.dp,
                                if (is30d) hk.crimson else hk.border,
                                RoundedCornerShape(10.dp),
                            ),
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.padding(vertical = 7.dp),
                        ) {
                            Text(
                                text = "Last 30 Days",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (is30d) hk.crimsonText else hk.inkPrimary,
                            )
                        }
                    }

                    Surface(
                        onClick = {
                            startDate = minDate
                            endDate = maxDate
                            pickingEnd = false
                            jumpCalendarTo(maxDate)
                        },
                        color = if (is3m) hk.crimsonSoft else hk.card,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .border(
                                1.dp,
                                if (is3m) hk.crimson else hk.border,
                                RoundedCornerShape(10.dp),
                            ),
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.padding(vertical = 7.dp),
                        ) {
                            Text(
                                text = "Last 3 Months",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (is3m) hk.crimsonText else hk.inkPrimary,
                            )
                        }
                    }
                }
                HorizontalDivider(color = hk.border.copy(alpha = 0.55f))

                // Month Navigation Bar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(
                        enabled = canPrev,
                        onClick = {
                            if (viewMonth > 1) {
                                viewMonth -= 1
                            } else {
                                viewYear -= 1
                                viewMonth = 12
                            }
                        },
                    ) {
                        Icon(
                            Icons.Rounded.ChevronLeft,
                            contentDescription = "Previous month",
                            tint = if (canPrev) hk.inkPrimary else hk.inkMuted.copy(alpha = 0.35f),
                        )
                    }

                    Text(
                        text = monthTitle,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = hk.inkPrimary,
                    )

                    IconButton(
                        enabled = canNext,
                        onClick = {
                            if (viewMonth < 12) {
                                viewMonth += 1
                            } else {
                                viewYear += 1
                                viewMonth = 1
                            }
                        },
                    ) {
                        Icon(
                            Icons.Rounded.ChevronRight,
                            contentDescription = "Next month",
                            tint = if (canNext) hk.inkPrimary else hk.inkMuted.copy(alpha = 0.35f),
                        )
                    }
                }

                // Weekday Labels + Range Day Grid (Sun..Sat)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp)
                        .padding(bottom = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    val weekdays = listOf("Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat")
                    Row(modifier = Modifier.fillMaxWidth()) {
                        weekdays.forEachIndexed { idx, wd ->
                            Box(contentAlignment = Alignment.Center, modifier = Modifier.weight(1f)) {
                                Text(
                                    text = wd,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = if (idx == 6) saturdayTextColor else hk.inkSecondary,
                                )
                            }
                        }
                    }

                    val totalCells = startOffset + daysInMonth
                    val rows = (totalCells + 6) / 7
                    for (r in 0 until rows) {
                        Row(modifier = Modifier.fillMaxWidth()) {
                            for (c in 0 until 7) {
                                val dayNum = (r * 7 + c) - startOffset + 1
                                if (dayNum !in 1..daysInMonth) {
                                    Box(modifier = Modifier.weight(1f).height(36.dp))
                                } else {
                                    val cellDate = if (isBs) {
                                        NepaliDateConverter.bsToAd(viewYear, viewMonth, dayNum)
                                    } else {
                                        LocalDate.of(viewYear, viewMonth, dayNum)
                                    }
                                    val isDisabled = cellDate == null || cellDate.isBefore(minDate) || cellDate.isAfter(maxDate)
                                    val isStart = cellDate != null && cellDate == startDate
                                    val isEnd = cellDate != null && cellDate == endDate
                                    val isEndpoint = isStart || isEnd
                                    val isInRange = cellDate != null && cellDate.isAfter(startDate) && cellDate.isBefore(endDate)
                                    val isToday = cellDate != null && cellDate == maxDate
                                    val isSaturday = c == 6

                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(36.dp)
                                            .background(
                                                when {
                                                    isInRange -> rangeBandBg
                                                    isStart && endDate.isAfter(startDate) -> rangeBandBg
                                                    isEnd && endDate.isAfter(startDate) -> rangeBandBg
                                                    else -> Color.Transparent
                                                },
                                                shape = when {
                                                    isStart && !isEnd -> RoundedCornerShape(topStart = 18.dp, bottomStart = 18.dp)
                                                    isEnd && !isStart -> RoundedCornerShape(topEnd = 18.dp, bottomEnd = 18.dp)
                                                    else -> RoundedCornerShape(0.dp)
                                                },
                                            )
                                            .clickable(enabled = !isDisabled) {
                                                cellDate?.let { handleDayTap(it) }
                                            },
                                    ) {
                                        Box(
                                            contentAlignment = Alignment.Center,
                                            modifier = Modifier
                                                .size(34.dp)
                                                .clip(CircleShape)
                                                .background(
                                                    when {
                                                        isEndpoint && !isDisabled -> endpointCircleBg
                                                        isToday && !isInRange -> hk.settledSoft
                                                        else -> Color.Transparent
                                                    }
                                                )
                                                .then(
                                                    if (isToday && !isEndpoint) {
                                                        Modifier.border(1.4.dp, hk.settledText, CircleShape)
                                                    } else Modifier
                                                ),
                                        ) {
                                            Text(
                                                text = "$dayNum",
                                                fontSize = 12.5.sp,
                                                fontWeight = if (isEndpoint || isToday || isInRange) FontWeight.ExtraBold else FontWeight.SemiBold,
                                                color = when {
                                                    isDisabled -> hk.inkMuted.copy(alpha = 0.32f)
                                                    isEndpoint -> Color.White
                                                    isInRange -> inRangeTextColor
                                                    isToday -> hk.settledText
                                                    isSaturday -> saturdayTextColor
                                                    else -> hk.inkPrimary
                                                },
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    Text(
                        text = if (pickingEnd) "Now tap an end date (or Apply for single day)" else "Tap a start date, then an end date",
                        fontSize = 11.5.sp,
                        color = hk.inkSecondary,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }

                // Footer Actions
                HorizontalDivider(color = hk.border.copy(alpha = 0.6f))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(hk.cardAlt)
                        .padding(start = 18.dp, end = 18.dp, top = 14.dp, bottom = 18.dp),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(onClick = onDismiss) {
                        Text("Cancel", color = hk.inkSecondary, fontWeight = FontWeight.SemiBold)
                    }
                    Spacer(Modifier.width(8.dp))
                    Button(
                        onClick = { onApply(startDate, endDate) },
                        colors = ButtonDefaults.buttonColors(containerColor = hk.crimson, contentColor = Color.White),
                        shape = RoundedCornerShape(10.dp),
                    ) {
                        Text("Apply Range", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MemberProfileDialog(
    api: ApiClient,
    cacheStore: LocalCacheStore,
    groupId: String,
    member: GroupMemberDto,
    myMemberId: String,
    currencyCode: String,
    onDismiss: () -> Unit,
) {
    val hk = LocalHisaabColors.current
    val toast = LocalToastController.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val isSelf = member.id == myMemberId
    val cachedMe = remember(isSelf) {
        if (isSelf) (context.applicationContext as? HisaabKitaabApp)?.sessionStore?.getCachedUser() else null
    }

    var avatarUrl by remember(member.id) { mutableStateOf(member.avatarUrl ?: cachedMe?.avatarUrl) }
    var email by remember(member.id) {
        mutableStateOf(
            member.email?.takeIf { it.isNotBlank() }
                ?: member.inviteEmail?.takeIf { it.isNotBlank() }
                ?: cachedMe?.email?.takeIf { it.isNotBlank() }
        )
    }
    var phoneNumber by remember(member.id) {
        mutableStateOf(
            member.phoneNumber?.takeIf { it.isNotBlank() }
                ?: cachedMe?.phoneNumber?.takeIf { it.isNotBlank() }
        )
    }

    val initialCachedQrs = remember(groupId, member.id, isSelf) {
        if (isSelf) cacheStore.getMyPaymentQrs() else cacheStore.getMemberPaymentQrs(groupId, member.id)
    }
    var qrs by remember(member.id) { mutableStateOf(initialCachedQrs.orEmpty()) }
    val qrBytesMap = remember(member.id) {
        mutableStateMapOf<String, ByteArray>().apply {
            initialCachedQrs.orEmpty().forEach { qr ->
                val key = if (isSelf) "my_${qr.method.uppercase()}" else "member_${member.id}_${qr.method.uppercase()}"
                cacheStore.getQrImageBytes(key)?.let { put(qr.method.uppercase(), it) }
            }
        }
    }
    var loadingQrs by remember(member.id) { mutableStateOf(initialCachedQrs == null) }
    var downloadingMethod by remember { mutableStateOf<String?>(null) }
    var zoomedQr by remember { mutableStateOf<Pair<PaymentQrDto, Any>?>(null) }

    LaunchedEffect(groupId, member.id, isSelf) {
        try {
            if (isSelf) {
                val res = api.listMyPaymentQrs()
                qrs = res.qrs
                cacheStore.saveMyPaymentQrs(res.qrs)
                for (qr in res.qrs) {
                    val key = "my_${qr.method.uppercase()}"
                    cacheStore.ensureQrImageCached(api, key, qr.updatedAt, qr.qrUrl)?.let {
                        qrBytesMap[qr.method.uppercase()] = it
                    }
                }
            } else {
                val res = api.getMemberPaymentQrs(groupId, member.id)
                qrs = res.qrs
                res.avatarUrl?.takeIf { it.isNotBlank() }?.let { avatarUrl = it }
                res.email?.takeIf { it.isNotBlank() }?.let { email = it }
                res.phoneNumber?.takeIf { it.isNotBlank() }?.let { phoneNumber = it }
                cacheStore.saveMemberPaymentQrs(groupId, member.id, res.qrs)
                for (qr in res.qrs) {
                    val key = "member_${member.id}_${qr.method.uppercase()}"
                    cacheStore.ensureQrImageCached(api, key, qr.updatedAt, qr.qrUrl)?.let {
                        qrBytesMap[qr.method.uppercase()] = it
                    }
                }
            }
        } catch (_: Exception) {
            // Keep cached profile & QRs if offline
        } finally {
            loadingQrs = false
        }
    }

    fun copyToClipboard(label: String, value: String) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        cm?.setPrimaryClip(ClipData.newPlainText(label, value))
        toast.show("$label copied", value, ToastKind.SUCCESS)
    }

    fun openDialer(phone: String) {
        runCatching {
            val intent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:${Uri.encode(phone)}"))
            context.startActivity(intent)
        }
    }

    fun openEmail(addr: String) {
        runCatching {
            val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:${Uri.encode(addr)}"))
            context.startActivity(intent)
        }
    }

    fun downloadQr(qr: PaymentQrDto) {
        val method = qr.method.uppercase()
        if (downloadingMethod != null) return
        val resolvedUrl = api.resolveAssetUrl(qr.qrUrl)
        val cachedBytes = qrBytesMap[method]
        if (resolvedUrl.isNullOrBlank() && cachedBytes == null) return
        val label = if (method == "BANK" && !qr.bankName.isNullOrBlank()) qr.bankName else formatPaymentMethodLabel(method)
        downloadingMethod = method
        scope.launch {
            val result = QrGallerySaver.saveQrToGallery(
                context = context,
                imageHttpClient = api.imageHttpClient,
                qrImageUrl = resolvedUrl,
                displayName = member.displayName,
                methodLabel = label,
                cachedBytes = cachedBytes,
            )
            downloadingMethod = null
            if (result.isSuccess) {
                toast.show("QR saved to Gallery", "${member.displayName}'s $label QR saved.", ToastKind.SUCCESS)
            } else {
                toast.show("Could not save QR", result.exceptionOrNull()?.message ?: "Please try again.", ToastKind.ERROR)
            }
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .widthIn(max = 440.dp)
                .fillMaxWidth(0.94f),
        ) {
            val compact = maxHeight < 530.dp
            Surface(
                color = hk.canvas,
                shape = RoundedCornerShape(24.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = maxHeight * (if (compact) 0.96f else 0.88f))
                    .border(1.dp, hk.border, RoundedCornerShape(24.dp)),
            ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                // Centered Crimson Hero Header
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.linearGradient(
                                listOf(Color(0xFF981926), Color(0xFF6D101A), Color(0xFF3D070E))
                            )
                        )
                        .padding(horizontal = 20.dp, vertical = 20.dp),
                ) {
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .size(32.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Close",
                            tint = Color.White.copy(alpha = 0.85f),
                            modifier = Modifier.size(20.dp),
                        )
                    }

                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        MemberAvatar(
                            name = member.displayName,
                            avatarUrl = avatarUrl,
                            size = 76.dp,
                            ringColor = Color(0xFFF6D277),
                        )
                        Text(
                            text = member.displayName,
                            color = Color.White,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 18.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            if (isSelf) {
                                Surface(
                                    color = Color.White.copy(alpha = 0.16f),
                                    shape = RoundedCornerShape(999.dp),
                                ) {
                                    Text(
                                        text = "You",
                                        color = Color.White,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 2.dp),
                                    )
                                }
                            }
                            if (member.role == "ADMIN") {
                                Surface(
                                    color = Color(0xFFF6D277).copy(alpha = 0.24f),
                                    shape = RoundedCornerShape(999.dp),
                                ) {
                                    Text(
                                        text = "Admin",
                                        color = Color(0xFFF6D277),
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 2.dp),
                                    )
                                }
                            }
                            if (member.status == "SHADOW") {
                                Surface(
                                    color = Color.White.copy(alpha = 0.16f),
                                    shape = RoundedCornerShape(999.dp),
                                ) {
                                    Text(
                                        text = "Guest",
                                        color = Color(0xFFF6D277),
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 2.dp),
                                    )
                                }
                            }
                            Surface(
                                color = Color.Black.copy(alpha = 0.28f),
                                shape = RoundedCornerShape(999.dp),
                            ) {
                                Text(
                                    text = if (member.netBalance == 0L) "Settled" else CurrencyFormatter.format(member.netBalance, currencyCode, showSign = true),
                                    fontFamily = JetBrainsMonoFamily,
                                    color = when {
                                        member.netBalance > 0L -> Color(0xFF6EE7B7)
                                        member.netBalance < 0L -> Color(0xFFFDA4AF)
                                        else -> Color.White.copy(alpha = 0.85f)
                                    },
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 2.dp),
                                )
                            }
                        }
                    }
                }

                // Scrollable Profile Body (Contact Info + All Payment QRs)
                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    // Contact Card (Phone & Email)
                    Surface(
                        color = hk.card,
                        shape = RoundedCornerShape(18.dp),
                        border = BorderStroke(1.dp, hk.border),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            val hasPhone = !phoneNumber.isNullOrBlank()
                            val hasEmail = !email.isNullOrBlank()

                            if (hasPhone) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { openDialer(phoneNumber!!) }
                                        .padding(horizontal = 14.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier
                                            .size(34.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(hk.settledSoft),
                                    ) {
                                        Icon(
                                            Icons.Rounded.Phone,
                                            contentDescription = null,
                                            tint = hk.settledText,
                                            modifier = Modifier.size(17.dp),
                                        )
                                    }
                                    Column(Modifier.weight(1f)) {
                                        Text("Phone", fontSize = 11.sp, color = hk.inkMuted, fontWeight = FontWeight.SemiBold)
                                        Text(
                                            text = phoneNumber!!,
                                            fontSize = 13.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = hk.inkPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    IconButton(
                                        onClick = { copyToClipboard("Phone", phoneNumber!!) },
                                        modifier = Modifier.size(34.dp),
                                    ) {
                                        Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy phone", tint = hk.inkSecondary, modifier = Modifier.size(17.dp))
                                    }
                                }
                            }

                            if (hasPhone && hasEmail) {
                                HorizontalDivider(color = hk.border.copy(alpha = 0.5f))
                            }

                            if (hasEmail) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { openEmail(email!!) }
                                        .padding(horizontal = 14.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier
                                            .size(34.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(hk.crimsonSoft),
                                    ) {
                                        Icon(
                                            Icons.Rounded.Email,
                                            contentDescription = null,
                                            tint = hk.crimsonText,
                                            modifier = Modifier.size(17.dp),
                                        )
                                    }
                                    Column(Modifier.weight(1f)) {
                                        Text("Email", fontSize = 11.sp, color = hk.inkMuted, fontWeight = FontWeight.SemiBold)
                                        Text(
                                            text = email!!,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = hk.inkPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    IconButton(
                                        onClick = { copyToClipboard("Email", email!!) },
                                        modifier = Modifier.size(34.dp),
                                    ) {
                                        Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy email", tint = hk.inkSecondary, modifier = Modifier.size(17.dp))
                                    }
                                }
                            }

                            if (!hasPhone && !hasEmail) {
                                Text(
                                    text = "No contact details added yet.",
                                    fontSize = 12.5.sp,
                                    color = hk.inkMuted,
                                    modifier = Modifier.padding(14.dp),
                                )
                            }
                        }
                    }

                    // Payment QRs Section
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Payment QRs",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = hk.inkPrimary,
                        )
                        if (!loadingQrs && qrs.isNotEmpty()) {
                            Text(
                                text = "${qrs.size} available",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = hk.inkMuted,
                            )
                        }
                    }

                    when {
                        loadingQrs -> {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 20.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                CircularProgressIndicator(color = hk.crimson, strokeWidth = 2.dp, modifier = Modifier.size(22.dp))
                            }
                        }
                        qrs.isEmpty() -> {
                            Surface(
                                color = hk.card,
                                shape = RoundedCornerShape(16.dp),
                                border = BorderStroke(1.dp, hk.border),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(
                                    text = "${member.displayName} hasn't uploaded any payment QRs yet.",
                                    fontSize = 12.5.sp,
                                    color = hk.inkMuted,
                                    modifier = Modifier.padding(14.dp),
                                )
                            }
                        }
                        else -> {
                            qrs.forEach { qr ->
                                val method = qr.method.uppercase()
                                val model: Any? = qrBytesMap[method] ?: api.resolveAssetUrl(qr.qrUrl)
                                val bankName = if (method == "BANK") qr.bankName?.takeIf { it.isNotBlank() } else null
                                val title = bankName ?: formatPaymentMethodLabel(method)
                                val isDownloadingThis = downloadingMethod == method

                                Surface(
                                    color = hk.card,
                                    shape = RoundedCornerShape(18.dp),
                                    border = BorderStroke(1.dp, hk.border),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(14.dp),
                                        verticalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        ) {
                                            Box(
                                                contentAlignment = Alignment.Center,
                                                modifier = Modifier
                                                    .size(38.dp)
                                                    .clip(RoundedCornerShape(10.dp))
                                                    .background(hk.cardAlt)
                                                    .border(1.dp, hk.border.copy(alpha = 0.7f), RoundedCornerShape(10.dp)),
                                            ) {
                                                PaymentMethodLogo(method = method, bankName = bankName, size = 24.dp)
                                            }
                                            Column(Modifier.weight(1f)) {
                                                Text(
                                                    text = title,
                                                    fontSize = 14.sp,
                                                    fontWeight = FontWeight.ExtraBold,
                                                    color = hk.inkPrimary,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                                if (bankName != null) {
                                                    Text(
                                                        text = "Bank Transfer",
                                                        fontSize = 11.sp,
                                                        color = hk.inkMuted,
                                                        fontWeight = FontWeight.SemiBold,
                                                    )
                                                }
                                            }
                                        }

                                        if (model != null) {
                                            Box(
                                                contentAlignment = Alignment.Center,
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clip(RoundedCornerShape(14.dp))
                                                    .background(Color.White)
                                                    .border(1.dp, hk.border.copy(alpha = 0.6f), RoundedCornerShape(14.dp))
                                                    .clickable { zoomedQr = qr to model }
                                                    .padding(10.dp),
                                            ) {
                                                AsyncImage(
                                                    model = model,
                                                    contentDescription = "$title QR",
                                                    contentScale = ContentScale.Fit,
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .heightIn(min = 150.dp, max = 200.dp),
                                                )
                                            }

                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            ) {
                                                OutlinedButton(
                                                    onClick = { zoomedQr = qr to model },
                                                    shape = RoundedCornerShape(10.dp),
                                                    border = BorderStroke(1.dp, hk.border),
                                                    colors = ButtonDefaults.outlinedButtonColors(
                                                        containerColor = hk.cardAlt,
                                                        contentColor = hk.inkPrimary,
                                                    ),
                                                    modifier = Modifier.weight(1f).height(40.dp),
                                                ) {
                                                    Icon(Icons.Rounded.QrCode2, null, tint = hk.crimsonText, modifier = Modifier.size(16.dp))
                                                    Spacer(Modifier.width(5.dp))
                                                    Text("Zoom", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                                }
                                                Button(
                                                    enabled = downloadingMethod == null,
                                                    onClick = { downloadQr(qr) },
                                                    shape = RoundedCornerShape(10.dp),
                                                    colors = ButtonDefaults.buttonColors(
                                                        containerColor = hk.settled,
                                                        contentColor = Color.White,
                                                    ),
                                                    modifier = Modifier.weight(1f).height(40.dp),
                                                ) {
                                                    if (isDownloadingThis) {
                                                        CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(15.dp))
                                                    } else {
                                                        Icon(Icons.Rounded.Download, null, modifier = Modifier.size(16.dp))
                                                        Spacer(Modifier.width(5.dp))
                                                        Text("Save QR", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        }
    }

    // Full-screen QR Zoom Viewer
    val activeZoom = zoomedQr
    if (activeZoom != null) {
        val (qr, model) = activeZoom
        val method = qr.method.uppercase()
        val bankName = if (method == "BANK") qr.bankName?.takeIf { it.isNotBlank() } else null
        val label = bankName ?: formatPaymentMethodLabel(method)
        Dialog(
            onDismissRequest = { zoomedQr = null },
            properties = DialogProperties(usePlatformDefaultWidth = false),
        ) {
            Surface(
                color = hk.card,
                shape = RoundedCornerShape(24.dp),
                modifier = Modifier
                    .fillMaxWidth(0.92f)
                    .widthIn(max = 390.dp)
                    .border(1.dp, hk.border, RoundedCornerShape(24.dp)),
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(hk.cardAlt)
                            .padding(horizontal = 18.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        PaymentMethodLogo(method = method, bankName = bankName, size = 24.dp)
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = "${member.displayName}'s $label QR",
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 15.sp,
                                color = hk.inkPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    HorizontalDivider(color = hk.border.copy(alpha = 0.6f))
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(18.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(Color.White)
                            .border(1.dp, hk.border.copy(alpha = 0.5f), RoundedCornerShape(16.dp))
                            .padding(14.dp),
                    ) {
                        AsyncImage(
                            model = model,
                            contentDescription = "$label full QR",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 240.dp, max = 380.dp),
                        )
                    }
                    HorizontalDivider(color = hk.border.copy(alpha = 0.6f))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(hk.cardAlt)
                            .padding(start = 18.dp, end = 18.dp, top = 14.dp, bottom = 18.dp),
                        horizontalArrangement = Arrangement.End,
                    ) {
                        Button(
                            onClick = { zoomedQr = null },
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = hk.crimson, contentColor = Color.White),
                        ) {
                            Text("Close", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}
