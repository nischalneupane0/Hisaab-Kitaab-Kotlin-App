package com.hisaabkitaab.app.ui.group

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.hisaabkitaab.app.data.local.CachedGroupBundle
import com.hisaabkitaab.app.data.local.LocalCacheStore
import com.hisaabkitaab.app.data.model.GroupDetailResponse
import com.hisaabkitaab.app.data.model.SettlementDto
import com.hisaabkitaab.app.data.remote.ApiClient
import com.hisaabkitaab.app.ui.components.LocalToastController
import com.hisaabkitaab.app.ui.components.OfflineModeBanner
import com.hisaabkitaab.app.ui.components.ToastKind
import com.hisaabkitaab.app.ui.dashboard.compressCoverUri
import com.hisaabkitaab.app.ui.theme.HisaabSizes
import com.hisaabkitaab.app.ui.theme.LocalHisaabColors
import com.hisaabkitaab.app.ui.theme.LocalIsOnline
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GroupSettingsScreen(
    api: ApiClient,
    cacheStore: LocalCacheStore,
    groupId: String,
    onBack: () -> Unit,
    onGroupRemoved: () -> Unit,
) {
    val hk = LocalHisaabColors.current
    val isOnline = LocalIsOnline.current
    val toast = LocalToastController.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val cached = remember(groupId) { cacheStore.getGroupBundle(groupId) }
    var detail by remember(groupId) { mutableStateOf<GroupDetailResponse?>(cached?.detail) }
    var settlements by remember(groupId) { mutableStateOf<List<SettlementDto>>(cached?.settlements ?: emptyList()) }
    var loading by remember(groupId) { mutableStateOf(cached == null) }

    var editName by remember(groupId) { mutableStateOf(cached?.detail?.group?.name.orEmpty()) }
    var editDesc by remember(groupId) { mutableStateOf(cached?.detail?.group?.description.orEmpty()) }
    var editAuto by remember(groupId) { mutableStateOf(cached?.detail?.group?.autoConfirmSettlements ?: false) }
    var initializedForm by remember(groupId) { mutableStateOf(cached != null) }

    var saving by remember { mutableStateOf(false) }
    var uploadingCover by remember { mutableStateOf(false) }
    var removingCover by remember { mutableStateOf(false) }
    var leaveConfirmOpen by remember { mutableStateOf(false) }
    var leavingGroup by remember { mutableStateOf(false) }
    var deleteConfirmOpen by remember { mutableStateOf(false) }
    var deletingGroup by remember { mutableStateOf(false) }

    fun requireOnline(action: String): Boolean {
        if (isOnline) return true
        toast.show(
            title = "Offline mode",
            body = "Connect to the internet to $action.",
            kind = ToastKind.INFO,
        )
        return false
    }

    fun refreshGroup(syncForm: Boolean = false) {
        if (!isOnline) {
            loading = false
            return
        }
        scope.launch {
            try {
                coroutineScope {
                    val d = async { api.getGroupDetail(groupId) }
                    val s = async { api.listSettlements(groupId) }
                    val newDetail = d.await()
                    val newSettlements = s.await().settlements
                    detail = newDetail
                    settlements = newSettlements
                    if (!initializedForm || syncForm) {
                        editName = newDetail.group.name
                        editDesc = newDetail.group.description
                        editAuto = newDetail.group.autoConfirmSettlements
                        initializedForm = true
                    }
                    val prev = cacheStore.getGroupBundle(groupId)
                    cacheStore.saveGroupBundle(
                        groupId,
                        CachedGroupBundle(
                            detail = newDetail,
                            expenses = prev?.expenses ?: emptyList(),
                            settlements = newSettlements,
                            cachedAtMs = System.currentTimeMillis(),
                        ),
                    )
                }
            } catch (_: Exception) {
                // Keep cached view if refresh fails
            } finally {
                loading = false
            }
        }
    }

    LaunchedEffect(groupId, isOnline) {
        if (isOnline) refreshGroup(syncForm = !initializedForm) else loading = false
    }

    val coverPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        if (!requireOnline("change the cover photo")) return@rememberLauncherForActivityResult
        uploadingCover = true
        scope.launch {
            try {
                val bytes = compressCoverUri(context, uri)
                if (bytes != null) {
                    api.uploadGroupCover(groupId, bytes, "image/jpeg")
                    toast.show("Cover photo updated!", "Everyone in the group can now see it.", ToastKind.SUCCESS)
                    refreshGroup()
                }
            } catch (e: Exception) {
                toast.show("Could not upload cover", e.message ?: "Please try again.", ToastKind.ERROR)
            } finally {
                uploadingCover = false
            }
        }
    }

    val d = detail
    val group = d?.group
    val isAdmin = d?.myRole == "ADMIN"
    val coverUrl = remember(group?.coverUrl) { api.resolveAssetUrl(group?.coverUrl) }
    val activeMemberCount = remember(d?.members) {
        d?.members?.count { it.status != "LEFT" } ?: 0
    }
    val allTransactionsSettled = remember(d?.members, settlements) {
        val membersList = d?.members ?: return@remember false
        val allBalancesZero = membersList.filter { it.status != "LEFT" }.all { it.netBalance == 0L }
        val noPendingSettlements = settlements.none { it.status == "PENDING" }
        allBalancesZero && noPendingSettlements
    }
    val hasUnsavedChanges = group != null && (
        editName.trim() != group.name ||
            editDesc.trim() != group.description ||
            editAuto != group.autoConfirmSettlements
        )
    val busy = saving || uploadingCover || removingCover || leavingGroup || deletingGroup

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
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            IconButton(
                                onClick = onBack,
                                modifier = Modifier.size(HisaabSizes.touchTarget),
                            ) {
                                Icon(
                                    Icons.AutoMirrored.Rounded.ArrowBack,
                                    contentDescription = "Back",
                                    tint = hk.inkPrimary,
                                    modifier = Modifier.size(HisaabSizes.iconNav),
                                )
                            }
                            Column(Modifier.weight(1f)) {
                                Text(
                                    text = "Group Settings",
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 18.sp,
                                    color = hk.inkPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (group != null) {
                                    Text(
                                        text = group.name,
                                        fontSize = 12.sp,
                                        color = hk.inkSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }

                        if (d != null) {
                            Surface(
                                color = if (isAdmin) hk.crimsonSoft else hk.card,
                                shape = RoundedCornerShape(999.dp),
                                modifier = Modifier
                                    .padding(end = 8.dp)
                                    .border(
                                        1.dp,
                                        if (isAdmin) hk.crimson.copy(alpha = 0.45f) else hk.border,
                                        RoundedCornerShape(999.dp),
                                    ),
                            ) {
                                Text(
                                    text = if (isAdmin) "Admin" else "Member",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (isAdmin) hk.crimsonText else hk.inkSecondary,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                )
                            }
                        }
                    }
                }
                HorizontalDivider(color = hk.border.copy(alpha = 0.55f))
                OfflineModeBanner(isOnline = isOnline)
            }
        },
    ) { padding ->
        if (loading && group == null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator(color = hk.crimson)
            }
            return@Scaffold
        }

        if (group == null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .padding(24.dp),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text("Unable to load group settings.", color = hk.inkSecondary, fontSize = 14.sp)
                    Button(
                        onClick = onBack,
                        colors = ButtonDefaults.buttonColors(containerColor = hk.crimson, contentColor = Color.White),
                    ) {
                        Text("Go Back", fontWeight = FontWeight.Bold)
                    }
                }
            }
            return@Scaffold
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // 1. Cover Photo Card
            SettingsSectionCard(
                icon = Icons.Rounded.PhotoCamera,
                iconBg = hk.crimsonSoft,
                iconTint = hk.crimsonText,
                title = "Cover Photo",
                subtitle = "Visible at the top of this group for all members",
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(152.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(
                            Brush.linearGradient(
                                listOf(Color(0xFF981926), Color(0xFF6B101A), Color(0xFF3A060D))
                            )
                        )
                        .border(1.dp, hk.border.copy(alpha = 0.65f), RoundedCornerShape(16.dp)),
                ) {
                    if (!coverUrl.isNullOrBlank()) {
                        AsyncImage(
                            model = coverUrl,
                            contentDescription = "Group cover photo",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.verticalGradient(
                                        listOf(Color.Transparent, Color.Black.copy(alpha = 0.58f))
                                    )
                                ),
                        )
                    } else {
                        Column(
                            modifier = Modifier
                                .align(Alignment.Center)
                                .padding(bottom = 14.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(CircleShape)
                                    .background(Color.White.copy(alpha = 0.16f)),
                            ) {
                                Icon(
                                    Icons.Rounded.AddPhotoAlternate,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(22.dp),
                                )
                            }
                            Text(
                                text = "No cover photo set",
                                color = Color.White.copy(alpha = 0.9f),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }

                    // Bottom overlay pill info
                    Row(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = group.name,
                            color = Color.White,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 15.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Surface(
                            color = Color.Black.copy(alpha = 0.45f),
                            shape = RoundedCornerShape(999.dp),
                        ) {
                            Text(
                                text = "$activeMemberCount member${if (activeMemberCount == 1) "" else "s"} · ${group.currencyCode}",
                                color = Color.White,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
                            )
                        }
                    }

                    if (uploadingCover || removingCover) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Color.Black.copy(alpha = 0.45f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            CircularProgressIndicator(color = Color.White, strokeWidth = 2.5.dp)
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    OutlinedButton(
                        enabled = !busy,
                        onClick = {
                            if (requireOnline("change the cover photo")) {
                                coverPicker.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            }
                        },
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, hk.border),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = hk.cardAlt,
                            contentColor = hk.inkPrimary,
                        ),
                        contentPadding = PaddingValues(vertical = 11.dp, horizontal = 14.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(
                            Icons.Rounded.PhotoCamera,
                            contentDescription = null,
                            tint = hk.crimsonText,
                            modifier = Modifier.size(17.dp),
                        )
                        Spacer(Modifier.width(7.dp))
                        Text(
                            text = if (uploadingCover) {
                                "Uploading..."
                            } else if (coverUrl.isNullOrBlank()) {
                                "Add Cover"
                            } else {
                                "Change Cover"
                            },
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }

                    if (!coverUrl.isNullOrBlank()) {
                        OutlinedButton(
                            enabled = !busy,
                            onClick = {
                                if (!requireOnline("remove the cover photo")) return@OutlinedButton
                                removingCover = true
                                scope.launch {
                                    try {
                                        api.deleteGroupCover(groupId)
                                        toast.show("Cover photo removed", kind = ToastKind.INFO)
                                        refreshGroup()
                                    } catch (e: Exception) {
                                        toast.show(
                                            "Could not remove cover",
                                            e.message ?: "Please try again.",
                                            ToastKind.ERROR,
                                        )
                                    } finally {
                                        removingCover = false
                                    }
                                }
                            },
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, hk.crimson.copy(alpha = 0.55f)),
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = hk.crimsonSoft,
                                contentColor = hk.crimsonText,
                            ),
                            contentPadding = PaddingValues(vertical = 11.dp, horizontal = 16.dp),
                        ) {
                            Icon(
                                Icons.Rounded.DeleteOutline,
                                contentDescription = null,
                                tint = hk.crimsonText,
                                modifier = Modifier.size(17.dp),
                            )
                            Spacer(Modifier.width(5.dp))
                            Text(
                                text = if (removingCover) "Removing..." else "Remove",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                }
            }

            // 2. Group Details & Preferences Card
            SettingsSectionCard(
                icon = if (isAdmin) Icons.Rounded.Tune else Icons.Rounded.Info,
                iconBg = hk.brassSoft,
                iconTint = hk.brassText,
                title = "Group Details",
                subtitle = if (isAdmin) {
                    "Update group name, description, and settlement behavior"
                } else {
                    "Only group admins can edit group details"
                },
            ) {
                if (isAdmin) {
                    OutlinedTextField(
                        value = editName,
                        onValueChange = { editName = it },
                        label = { Text("Group Name") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = hk.crimson,
                            unfocusedBorderColor = hk.border,
                            focusedLabelColor = hk.crimsonText,
                            unfocusedLabelColor = hk.inkSecondary,
                            focusedTextColor = hk.inkPrimary,
                            unfocusedTextColor = hk.inkPrimary,
                            focusedContainerColor = hk.cardAlt,
                            unfocusedContainerColor = hk.cardAlt,
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    )

                    OutlinedTextField(
                        value = editDesc,
                        onValueChange = { editDesc = it },
                        label = { Text("Description (optional)") },
                        maxLines = 3,
                        shape = RoundedCornerShape(12.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = hk.crimson,
                            unfocusedBorderColor = hk.border,
                            focusedLabelColor = hk.crimsonText,
                            unfocusedLabelColor = hk.inkSecondary,
                            focusedTextColor = hk.inkPrimary,
                            unfocusedTextColor = hk.inkPrimary,
                            focusedContainerColor = hk.cardAlt,
                            unfocusedContainerColor = hk.cardAlt,
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    )

                    // Auto-confirm settlements toggle row
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(hk.cardAlt)
                            .border(1.dp, hk.border.copy(alpha = 0.65f), RoundedCornerShape(14.dp))
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = "Auto-confirm settlements",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                color = hk.inkPrimary,
                            )
                            Text(
                                text = "Mark payments confirmed immediately without waiting for the receiver.",
                                fontSize = 12.sp,
                                lineHeight = 16.sp,
                                color = hk.inkSecondary,
                            )
                        }
                        Switch(
                            checked = editAuto,
                            onCheckedChange = { editAuto = it },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = Color.White,
                                checkedTrackColor = hk.settled,
                                uncheckedThumbColor = hk.inkMuted,
                                uncheckedTrackColor = hk.card,
                                uncheckedBorderColor = hk.border,
                            ),
                        )
                    }

                    Button(
                        enabled = !busy && editName.isNotBlank() && hasUnsavedChanges,
                        onClick = {
                            if (!requireOnline("save group settings")) return@Button
                            saving = true
                            scope.launch {
                                try {
                                    api.updateGroup(groupId, editName.trim(), editDesc.trim(), editAuto)
                                    toast.show(
                                        "Group settings saved",
                                        "Changes are live for everyone.",
                                        ToastKind.SUCCESS,
                                    )
                                    refreshGroup(syncForm = true)
                                } catch (e: Exception) {
                                    toast.show(
                                        "Failed to update",
                                        e.message ?: "Please try again.",
                                        ToastKind.ERROR,
                                    )
                                } finally {
                                    saving = false
                                }
                            }
                        },
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = hk.crimson,
                            contentColor = Color.White,
                            disabledContainerColor = hk.border.copy(alpha = 0.45f),
                            disabledContentColor = hk.inkMuted,
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp),
                    ) {
                        if (saving) {
                            CircularProgressIndicator(
                                color = Color.White,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(8.dp))
                            Text("Saving...", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                        } else {
                            Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = if (hasUnsavedChanges) "Save Changes" else "All Changes Saved",
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp,
                            )
                        }
                    }
                } else {
                    SettingsReadOnlyRow(label = "Group Name", value = group.name)
                    if (group.description.isNotBlank()) {
                        HorizontalDivider(color = hk.border.copy(alpha = 0.45f))
                        SettingsReadOnlyRow(label = "Description", value = group.description)
                    }
                    HorizontalDivider(color = hk.border.copy(alpha = 0.45f))
                    SettingsReadOnlyRow(label = "Currency", value = group.currencyCode)
                    HorizontalDivider(color = hk.border.copy(alpha = 0.45f))
                    SettingsReadOnlyRow(
                        label = "Settlement Confirmation",
                        value = if (group.autoConfirmSettlements) "Automatic" else "Receiver confirms",
                    )
                }
            }

            // 3. Membership & Danger Zone Card
            Surface(
                color = hk.card,
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, hk.crimson.copy(alpha = 0.35f), RoundedCornerShape(20.dp)),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .background(hk.crimsonSoft),
                            ) {
                                Icon(
                                    Icons.Rounded.WarningAmber,
                                    contentDescription = null,
                                    tint = hk.crimsonText,
                                    modifier = Modifier.size(19.dp),
                                )
                            }
                            Column {
                                Text(
                                    text = "Group Membership",
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = hk.inkPrimary,
                                )
                                Text(
                                    text = if (allTransactionsSettled) {
                                        "All balances are settled"
                                    } else {
                                        "Settle everything first to leave or delete"
                                    },
                                    fontSize = 11.sp,
                                    color = hk.inkSecondary,
                                )
                            }
                        }

                        Surface(
                            color = if (allTransactionsSettled) hk.settledSoft else hk.brassSoft,
                            shape = RoundedCornerShape(999.dp),
                            modifier = Modifier.border(
                                1.dp,
                                if (allTransactionsSettled) hk.settled.copy(alpha = 0.45f) else hk.brass.copy(alpha = 0.45f),
                                RoundedCornerShape(999.dp),
                            ),
                        ) {
                            Text(
                                text = if (allTransactionsSettled) "Settled" else "Unsettled",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (allTransactionsSettled) hk.settledText else hk.brassText,
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
                            )
                        }
                    }

                    if (!allTransactionsSettled) {
                        Surface(
                            color = hk.brassSoft.copy(alpha = 0.7f),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(1.dp, hk.brass.copy(alpha = 0.35f), RoundedCornerShape(12.dp)),
                        ) {
                            Text(
                                text = "All member balances must be 0 and all pending payments must be confirmed before leaving or deleting this group.",
                                fontSize = 12.sp,
                                lineHeight = 17.sp,
                                color = hk.inkSecondary,
                                modifier = Modifier.padding(11.dp),
                            )
                        }
                    }

                    // Leave Group Action Row
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(hk.cardAlt)
                            .border(1.dp, hk.border.copy(alpha = 0.6f), RoundedCornerShape(14.dp))
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = "Leave Group",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                color = hk.inkPrimary,
                            )
                            Text(
                                text = "Remove yourself from this group. You'll need a new invite to rejoin.",
                                fontSize = 11.sp,
                                lineHeight = 15.sp,
                                color = hk.inkSecondary,
                            )
                        }
                        OutlinedButton(
                            enabled = allTransactionsSettled && !busy,
                            onClick = {
                                if (requireOnline("leave this group")) {
                                    leaveConfirmOpen = true
                                }
                            },
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(
                                1.dp,
                                if (allTransactionsSettled) hk.crimson.copy(alpha = 0.6f) else hk.border.copy(alpha = 0.5f),
                            ),
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = hk.card,
                                contentColor = hk.crimsonText,
                                disabledContainerColor = hk.card,
                                disabledContentColor = hk.inkMuted,
                            ),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.Logout, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(5.dp))
                            Text("Leave", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }

                    // Admin Delete Group Action Row
                    if (isAdmin) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(hk.crimsonSoft.copy(alpha = 0.55f))
                                .border(1.dp, hk.crimson.copy(alpha = 0.35f), RoundedCornerShape(14.dp))
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = "Delete Group",
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = hk.crimsonText,
                                )
                                Text(
                                    text = "Permanently deletes this group and revokes invites for all members.",
                                    fontSize = 11.sp,
                                    lineHeight = 15.sp,
                                    color = hk.inkSecondary,
                                )
                            }
                            Button(
                                enabled = allTransactionsSettled && !busy,
                                onClick = {
                                    if (requireOnline("delete this group")) {
                                        deleteConfirmOpen = true
                                    }
                                },
                                shape = RoundedCornerShape(10.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = hk.crimson,
                                    contentColor = Color.White,
                                    disabledContainerColor = hk.border.copy(alpha = 0.45f),
                                    disabledContentColor = hk.inkMuted,
                                ),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                            ) {
                                Icon(Icons.Rounded.Delete, contentDescription = null, modifier = Modifier.size(15.dp))
                                Spacer(Modifier.width(5.dp))
                                Text("Delete", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(12.dp))
        }
    }

    if (leaveConfirmOpen && group != null) {
        AlertDialog(
            onDismissRequest = { if (!leavingGroup) leaveConfirmOpen = false },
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
                                leaveConfirmOpen = false
                                toast.show("Left group", "You left \"${group.name}\".", ToastKind.INFO)
                                onGroupRemoved()
                            } catch (e: Exception) {
                                toast.show("Cannot leave group", e.message ?: "Please try again.", ToastKind.ERROR)
                            } finally {
                                leavingGroup = false
                            }
                        }
                    },
                ) { Text(if (leavingGroup) "Leaving..." else "Leave Group", fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                TextButton(enabled = !leavingGroup, onClick = { leaveConfirmOpen = false }) {
                    Text("Cancel", color = hk.inkSecondary, fontWeight = FontWeight.SemiBold)
                }
            },
        )
    }

    if (deleteConfirmOpen && group != null) {
        AlertDialog(
            onDismissRequest = { if (!deletingGroup) deleteConfirmOpen = false },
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
                                deleteConfirmOpen = false
                                toast.show("Group deleted", "\"${group.name}\" has been permanently deleted.", ToastKind.INFO)
                                onGroupRemoved()
                            } catch (e: Exception) {
                                toast.show("Cannot delete group", e.message ?: "Please try again.", ToastKind.ERROR)
                            } finally {
                                deletingGroup = false
                            }
                        }
                    },
                ) { Text(if (deletingGroup) "Deleting..." else "Delete Group", fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                TextButton(enabled = !deletingGroup, onClick = { deleteConfirmOpen = false }) {
                    Text("Cancel", color = hk.inkSecondary, fontWeight = FontWeight.SemiBold)
                }
            },
        )
    }
}

@Composable
private fun SettingsSectionCard(
    icon: ImageVector,
    iconBg: Color,
    iconTint: Color,
    title: String,
    subtitle: String,
    content: @Composable ColumnScope.() -> Unit,
) {
    val hk = LocalHisaabColors.current
    Surface(
        color = hk.card,
        shape = RoundedCornerShape(20.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, hk.border.copy(alpha = 0.7f), RoundedCornerShape(20.dp)),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(iconBg),
                ) {
                    Icon(icon, contentDescription = null, tint = iconTint, modifier = Modifier.size(19.dp))
                }
                Column(Modifier.weight(1f)) {
                    Text(title, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, color = hk.inkPrimary)
                    Text(subtitle, fontSize = 11.sp, color = hk.inkSecondary)
                }
            }
            content()
        }
    }
}

@Composable
private fun SettingsReadOnlyRow(
    label: String,
    value: String,
) {
    val hk = LocalHisaabColors.current
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(label, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = hk.inkMuted)
        Text(value, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = hk.inkPrimary)
    }
}
