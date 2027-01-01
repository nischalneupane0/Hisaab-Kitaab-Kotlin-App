package com.hisaabkitaab.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountBalance
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.hisaabkitaab.app.core.banks.NepalBanks
import com.hisaabkitaab.app.ui.theme.LocalHisaabColors

/**
 * Searchable, categorized Nepal Bank picker showing all 55 NRB-licensed banks
 * with their compressed transparent logo headers.
 */
@Composable
fun NepalBankPickerDialog(
    selectedBank: String,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val hk = LocalHisaabColors.current
    var query by remember { mutableStateOf("") }

    val filteredGroups = remember(query) {
        val q = query.trim().lowercase()
        if (q.isEmpty()) {
            NepalBanks.groups
        } else {
            NepalBanks.groups.mapNotNull { group ->
                val matches = group.banks.filter { it.lowercase().contains(q) }
                if (matches.isEmpty()) null else group.copy(banks = matches)
            }
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            color = hk.card,
            shape = RoundedCornerShape(24.dp),
            tonalElevation = 8.dp,
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .fillMaxHeight(0.82f)
                .widthIn(max = 440.dp)
                .border(1.dp, hk.border, RoundedCornerShape(24.dp)),
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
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
                        Icon(
                            imageVector = Icons.Rounded.AccountBalance,
                            contentDescription = null,
                            tint = hk.crimsonText,
                            modifier = Modifier.size(20.dp),
                        )
                        Column {
                            Text(
                                text = "Select Bank (Nepal)",
                                fontSize = 16.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = hk.inkPrimary,
                            )
                            Text(
                                text = "${NepalBanks.allBanks.size} NRB-licensed banks & finance companies",
                                fontSize = 11.5.sp,
                                color = hk.inkSecondary,
                            )
                        }
                    }
                    IconButton(onClick = onDismiss, modifier = Modifier.size(36.dp)) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Close",
                            tint = hk.inkSecondary,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
                HorizontalDivider(color = hk.border.copy(alpha = 0.6f))

                // Search bar
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(hk.card)
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                ) {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        placeholder = {
                            Text(
                                "Search bank (e.g. Nabil, NIC Asia, Muktinath)...",
                                fontSize = 13.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                        leadingIcon = {
                            Icon(
                                Icons.Rounded.Search,
                                contentDescription = null,
                                tint = hk.inkMuted,
                                modifier = Modifier.size(18.dp),
                            )
                        },
                        trailingIcon = {
                            if (query.isNotEmpty()) {
                                IconButton(onClick = { query = "" }) {
                                    Icon(
                                        Icons.Rounded.Close,
                                        contentDescription = "Clear search",
                                        tint = hk.inkMuted,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = hk.cardAlt,
                            unfocusedContainerColor = hk.cardAlt,
                            focusedTextColor = hk.inkPrimary,
                            unfocusedTextColor = hk.inkPrimary,
                            focusedBorderColor = hk.crimson,
                            unfocusedBorderColor = hk.border,
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                // Clear selection row if a bank is already selected
                if (selectedBank.isNotBlank()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                onSelect("")
                                onDismiss()
                            }
                            .padding(horizontal = 18.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = "Clear selected bank",
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = hk.crimsonText,
                        )
                        Icon(
                            Icons.Rounded.Close,
                            contentDescription = null,
                            tint = hk.crimsonText,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                    HorizontalDivider(color = hk.border.copy(alpha = 0.5f))
                }

                if (filteredGroups.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .padding(24.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "No matching banks found for \"$query\"",
                            fontSize = 13.sp,
                            color = hk.inkMuted,
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        contentPadding = PaddingValues(bottom = 14.dp),
                    ) {
                        filteredGroups.forEach { group ->
                            item(key = "header_${group.category}") {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(hk.cardAlt)
                                        .padding(horizontal = 16.dp, vertical = 7.dp),
                                ) {
                                    Text(
                                        text = group.category.uppercase(),
                                        fontSize = 10.5.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        letterSpacing = 0.7.sp,
                                        color = hk.inkMuted,
                                    )
                                }
                            }
                            items(group.banks, key = { it }) { bank ->
                                val isSelected = bank == selectedBank
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(if (isSelected) hk.crimsonSoft else Color.Transparent)
                                        .clickable {
                                            onSelect(bank)
                                            onDismiss()
                                        }
                                        .padding(horizontal = 16.dp, vertical = 11.dp),
                                ) {
                                    PaymentMethodLogo(
                                        method = "BANK",
                                        bankName = bank,
                                        size = 26.dp,
                                    )
                                    Text(
                                        text = bank,
                                        fontSize = 13.5.sp,
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                        color = if (isSelected) hk.crimsonText else hk.inkPrimary,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f),
                                    )
                                    if (isSelected) {
                                        Icon(
                                            imageVector = Icons.Rounded.Check,
                                            contentDescription = "Selected",
                                            tint = hk.crimsonText,
                                            modifier = Modifier.size(18.dp),
                                        )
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
