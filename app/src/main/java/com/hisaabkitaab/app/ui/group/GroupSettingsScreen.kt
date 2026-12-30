package com.hisaabkitaab.app.ui.group

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.hisaabkitaab.app.core.media.CompressedCoverImage
import com.hisaabkitaab.app.core.media.CoverImageCompressor
import com.hisaabkitaab.app.data.local.CachedGroupBundle
import com.hisaabkitaab.app.data.local.LocalCacheStore
import com.hisaabkitaab.app.data.model.GroupDetailResponse
import com.hisaabkitaab.app.data.model.SettlementDto
import com.hisaabkitaab.app.data.remote.ApiClient
import com.hisaabkitaab.app.ui.components.CoverCropDialog
import com.hisaabkitaab.app.ui.components.LocalToastController
import com.hisaabkitaab.app.ui.components.OfflineModeBanner
import com.hisaabkitaab.app.ui.components.ToastKind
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
    var pendingCropUri by remember { mutableStateOf<Uri?>(null) }
    var removeCoverConfirmOpen by remember { mutableStateOf(false) }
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
        pendingCropUri = uri
    }

    fun uploadCroppedCover(cover: CompressedCoverImage) {
        if (!requireOnline("change the cover photo")) return
        uploadingCover = true
        scope.launch {
            try {
                val res = api.uploadGroupCover(groupId, cover.bytes, cover.mimeType)
                // Immediately swap in the new cover URL so the banner refreshes seamlessly
                detail = detail?.let { current ->
                    current.copy(group = current.group.copy(coverUrl = res.coverUrl))
                }
                toast.show("Cover photo updated!", "Everyone in the group can now see it.", ToastKind.SUCCESS)
                refreshGroup()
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
    val otherActiveMembers = remember(d?.members, d?.myMemberId) {
        (d?.members ?: emptyList())
            .filter { it.status == "ACTIVE" && it.id != d?.myMemberId }
            .sortedWith(compareBy({ it.joinedAt }, { it.id }))
    }
    val isOnlyActiveMember = otherActiveMembers.isEmpty()
    val nextAdminCandidate = remember(isAdmin, otherActiveMembers) {
        if (isAdmin && otherActiveMembers.none { it.role == "ADMIN" }) {
            otherActiveMembers.firstOrNull()
        } else null
    }
    val allTransactionsSettled = remember(d?.members, settlements) {
        val membersList = d?.members ?: return@remember false
        val allBalancesZero = membersList.filter { it.status != "LEFT" }.all { it.netBalance == 0L }
        val noPendingSettlements = settlements.none { it.status == "PENDING" }
        allBalancesZero && noPendingSettlements
    }
    val hasUnsavedChanges = group != null && isAdmin && (
        editName.trim() != group.name ||
            editDesc.trim() != group.description ||
            editAuto != group.autoConfirmSettlements
        )
    val busy = saving || uploadingCover || removingCover || leavingGroup || deletingGroup

    fun saveChanges() {
        if (!requireOnline("save group settings")) return
        if (editName.isBlank()) return
        saving = true
        scope.launch {
            try {
                api.updateGroup(groupId, editName.trim(), editDesc.trim(), editAuto)
                toast.show("Group settings saved", "Changes are live for everyone.", ToastKind.SUCCESS)
                refreshGroup(syncForm = true)
            } catch (e: Exception) {
                toast.show("Failed to update", e.message ?: "Please try again.", ToastKind.ERROR)
            } finally {
                saving = false
            }
        }
    }

    Scaffold(
        containerColor = hk.canvas,
        topBar = {
            Column {
                Surface(
                    color = hk.cardAlt,
                    shadowElevation = 0.dp,
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .statusBarsPadding()
                            .padding(horizontal = 8.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp),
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
                                        text = "${group.name} · ${if (isAdmin) "Admin" else "Member"}",
                                        fontSize = 12.sp,
                                        color = hk.inkSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }

                        AnimatedVisibility(
                            visible = hasUnsavedChanges || saving,
                            enter = fadeIn() + scaleIn(initialScale = 0.92f),
                            exit = fadeOut() + scaleOut(targetScale = 0.92f),
                        ) {
                            Button(
                                enabled = !busy && editName.isNotBlank(),
                                onClick = { saveChanges() },
                                shape = RoundedCornerShape(999.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = hk.crimson,
                                    contentColor = Color.White,
                                ),
                                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 0.dp),
                                modifier = Modifier
                                    .padding(end = 6.dp)
                                    .height(36.dp),
                            ) {
                                if (saving) {
                                    CircularProgressIndicator(
                                        color = Color.White,
                                        strokeWidth = 2.dp,
                                        modifier = Modifier.size(15.dp),
                                    )
                                } else {
                                    Text("Save", fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
                HorizontalDivider(color = hk.border.copy(alpha = 0.5f))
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
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            // 1. Sleek Hero Cover Photo Card (no redundant extra header!)
            Surface(
                color = hk.card,
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, hk.border.copy(alpha = 0.65f), RoundedCornerShape(20.dp)),
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(CoverImageCompressor.COVER_ASPECT_RATIO)
                            .background(
                                Brush.linearGradient(
                                    listOf(Color(0xFF981926), Color(0xFF6B101A), Color(0xFF3A060D))
                                )
                            ),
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
                                            listOf(Color.Transparent, Color.Black.copy(alpha = 0.62f))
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
                                        .size(42.dp)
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
                                    text = "Add a group cover photo",
                                    color = Color.White.copy(alpha = 0.9f),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }

                        Row(
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = group.name,
                                color = Color.White,
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 16.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            Spacer(Modifier.width(8.dp))
                            Surface(
                                color = Color.Black.copy(alpha = 0.42f),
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
                                    .background(Color.Black.copy(alpha = 0.52f)),
                                contentAlignment = Alignment.Center,
                            ) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    CircularProgressIndicator(
                                        color = Color.White,
                                        strokeWidth = 2.5.dp,
                                        modifier = Modifier.size(30.dp),
                                    )
                                    Surface(
                                        color = Color.Black.copy(alpha = 0.55f),
                                        shape = RoundedCornerShape(999.dp),
                                    ) {
                                        Text(
                                            text = if (uploadingCover) "Uploading cover..." else "Removing cover...",
                                            color = Color.White,
                                            fontSize = 11.5.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Clean integrated action strip directly beneath cover
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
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
                            contentPadding = PaddingValues(vertical = 9.dp, horizontal = 12.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            if (uploadingCover) {
                                CircularProgressIndicator(
                                    color = hk.crimsonText,
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.size(15.dp),
                                )
                            } else {
                                Icon(
                                    Icons.Rounded.PhotoCamera,
                                    contentDescription = null,
                                    tint = hk.crimsonText,
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = when {
                                    uploadingCover -> "Uploading..."
                                    coverUrl.isNullOrBlank() -> "Add Cover Photo"
                                    else -> "Change Cover"
                                },
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Bold,
                            )
                        }

                        if (!coverUrl.isNullOrBlank()) {
                            OutlinedButton(
                                enabled = !busy,
                                onClick = {
                                    if (requireOnline("remove the cover photo")) {
                                        removeCoverConfirmOpen = true
                                    }
                                },
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, hk.crimson.copy(alpha = 0.45f)),
                                colors = ButtonDefaults.outlinedButtonColors(
                                    containerColor = hk.crimsonSoft.copy(alpha = 0.65f),
                                    contentColor = hk.crimsonText,
                                ),
                                contentPadding = PaddingValues(vertical = 9.dp, horizontal = 14.dp),
                            ) {
                                Icon(
                                    Icons.Rounded.DeleteOutline,
                                    contentDescription = null,
                                    tint = hk.crimsonText,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(Modifier.width(4.dp))
                                Text(
                                    text = if (removingCover) "..." else "Remove",
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                        }
                    }
                }
            }

            // 2. General Section (flat grouped card — zero nested boxes or notched labels!)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "GROUP DETAILS",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 0.8.sp,
                        color = hk.inkMuted,
                    )
                    if (!isAdmin) {
                        Text(
                            text = "Admin editable",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            color = hk.inkMuted,
                        )
                    }
                }

                Surface(
                    color = hk.card,
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, hk.border.copy(alpha = 0.65f), RoundedCornerShape(20.dp)),
                ) {
                    if (isAdmin) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(14.dp),
                            ) {
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(
                                        text = "Group Name",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = hk.inkSecondary,
                                    )
                                    OutlinedTextField(
                                        value = editName,
                                        onValueChange = { editName = it },
                                        placeholder = { Text("Enter group name", color = hk.inkMuted) },
                                        singleLine = true,
                                        shape = RoundedCornerShape(12.dp),
                                        colors = OutlinedTextFieldDefaults.colors(
                                            focusedBorderColor = hk.crimson,
                                            unfocusedBorderColor = hk.border.copy(alpha = 0.8f),
                                            focusedTextColor = hk.inkPrimary,
                                            unfocusedTextColor = hk.inkPrimary,
                                            focusedContainerColor = hk.cardAlt,
                                            unfocusedContainerColor = hk.cardAlt,
                                        ),
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                }

                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(
                                        text = "Description",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = hk.inkSecondary,
                                    )
                                    OutlinedTextField(
                                        value = editDesc,
                                        onValueChange = { editDesc = it },
                                        placeholder = { Text("Add an optional note about this group", color = hk.inkMuted) },
                                        maxLines = 3,
                                        shape = RoundedCornerShape(12.dp),
                                        colors = OutlinedTextFieldDefaults.colors(
                                            focusedBorderColor = hk.crimson,
                                            unfocusedBorderColor = hk.border.copy(alpha = 0.8f),
                                            focusedTextColor = hk.inkPrimary,
                                            unfocusedTextColor = hk.inkPrimary,
                                            focusedContainerColor = hk.cardAlt,
                                            unfocusedContainerColor = hk.cardAlt,
                                        ),
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                }
                            }

                            HorizontalDivider(color = hk.border.copy(alpha = 0.45f))

                            // Clean native toggle row (no inner border box!)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 14.dp),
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
                                        text = "Confirm recorded payments immediately without receiver approval.",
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
                                        uncheckedTrackColor = hk.cardAlt,
                                        uncheckedBorderColor = hk.border,
                                    ),
                                )
                            }

                            AnimatedVisibility(visible = hasUnsavedChanges || saving) {
                                Column {
                                    HorizontalDivider(color = hk.border.copy(alpha = 0.45f))
                                    Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                                        Button(
                                            enabled = !busy && editName.isNotBlank(),
                                            onClick = { saveChanges() },
                                            shape = RoundedCornerShape(12.dp),
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = hk.crimson,
                                                contentColor = Color.White,
                                            ),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(46.dp),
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
                                                Text("Save Changes", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    } else {
                        Column(modifier = Modifier.fillMaxWidth()) {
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
                }
            }

            // 3. Membership Section (single crisp grouped card with clean dividers — zero nested boxes!)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "GROUP MEMBERSHIP",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 0.8.sp,
                        color = hk.inkMuted,
                    )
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
                            text = if (allTransactionsSettled) "All Settled" else "Unsettled",
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (allTransactionsSettled) hk.settledText else hk.brassText,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 2.dp),
                        )
                    }
                }

                Surface(
                    color = hk.card,
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, hk.border.copy(alpha = 0.65f), RoundedCornerShape(20.dp)),
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        if (!allTransactionsSettled) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(hk.brassSoft.copy(alpha = 0.5f))
                                    .padding(horizontal = 16.dp, vertical = 11.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Icon(
                                    Icons.Rounded.Info,
                                    contentDescription = null,
                                    tint = hk.brassText,
                                    modifier = Modifier.size(17.dp),
                                )
                                Text(
                                    text = "Settle all balances and pending payments to leave or delete.",
                                    fontSize = 12.sp,
                                    lineHeight = 16.sp,
                                    color = hk.inkSecondary,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            HorizontalDivider(color = hk.border.copy(alpha = 0.45f))
                        }

                        // Leave Group Row
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(CircleShape)
                                    .background(hk.cardAlt),
                            ) {
                                Icon(
                                    Icons.AutoMirrored.Rounded.Logout,
                                    contentDescription = null,
                                    tint = if (allTransactionsSettled) hk.crimsonText else hk.inkMuted,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = "Leave Group",
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = hk.inkPrimary,
                                )
                                Text(
                                    text = when {
                                        isOnlyActiveMember -> "You're the only member — leaving deletes this group."
                                        nextAdminCandidate != null -> "Admin role transfers to ${nextAdminCandidate.displayName}."
                                        else -> "You'll need a new invite to rejoin."
                                    },
                                    fontSize = 12.sp,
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
                                    if (allTransactionsSettled) hk.crimson.copy(alpha = 0.6f) else hk.border.copy(alpha = 0.6f),
                                ),
                                colors = ButtonDefaults.outlinedButtonColors(
                                    containerColor = Color.Transparent,
                                    contentColor = hk.crimsonText,
                                    disabledContainerColor = Color.Transparent,
                                    disabledContentColor = hk.inkMuted,
                                ),
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                                modifier = Modifier.height(36.dp),
                            ) {
                                Text("Leave", fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                            }
                        }

                        if (isAdmin) {
                            HorizontalDivider(color = hk.border.copy(alpha = 0.45f))

                            // Admin Delete Group Row
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .size(38.dp)
                                        .clip(CircleShape)
                                        .background(hk.crimsonSoft),
                                ) {
                                    Icon(
                                        Icons.Rounded.DeleteOutline,
                                        contentDescription = null,
                                        tint = if (allTransactionsSettled) hk.crimsonText else hk.crimsonText.copy(alpha = 0.55f),
                                        modifier = Modifier.size(19.dp),
                                    )
                                }
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        text = "Delete Group",
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = hk.crimsonText,
                                    )
                                    Text(
                                        text = "Permanently deletes for everyone.",
                                        fontSize = 12.sp,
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
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                                    modifier = Modifier.height(36.dp),
                                ) {
                                    Text("Delete", fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(10.dp))
        }
    }

    val cropUri = pendingCropUri
    if (cropUri != null) {
        CoverCropDialog(
            imageUri = cropUri,
            confirmLabel = "Upload Cover",
            onDismiss = { pendingCropUri = null },
            onCropped = { compressed ->
                pendingCropUri = null
                uploadCroppedCover(compressed)
            },
        )
    }

    if (removeCoverConfirmOpen && group != null) {
        AlertDialog(
            onDismissRequest = { if (!removingCover) removeCoverConfirmOpen = false },
            containerColor = hk.card,
            title = { Text("Remove cover photo?", fontWeight = FontWeight.Bold, color = hk.inkPrimary) },
            text = {
                Text(
                    "Are you sure you want to remove the cover photo for \"${group.name}\"? The group will return to the default banner.",
                    color = hk.inkSecondary,
                    fontSize = 13.sp,
                    lineHeight = 19.sp,
                )
            },
            confirmButton = {
                Button(
                    enabled = !removingCover,
                    colors = ButtonDefaults.buttonColors(containerColor = hk.crimson, contentColor = Color.White),
                    shape = RoundedCornerShape(10.dp),
                    onClick = {
                        removingCover = true
                        scope.launch {
                            try {
                                api.deleteGroupCover(groupId)
                                removeCoverConfirmOpen = false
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
                ) { Text(if (removingCover) "Removing..." else "Remove", fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                TextButton(enabled = !removingCover, onClick = { removeCoverConfirmOpen = false }) {
                    Text("Cancel", color = hk.inkSecondary, fontWeight = FontWeight.SemiBold)
                }
            },
        )
    }

    if (leaveConfirmOpen && group != null) {
        AlertDialog(
            onDismissRequest = { if (!leavingGroup) leaveConfirmOpen = false },
            containerColor = hk.card,
            title = {
                Text(
                    text = if (isOnlyActiveMember) "Leave & delete group?" else "Leave group?",
                    fontWeight = FontWeight.Bold,
                    color = hk.inkPrimary,
                )
            },
            text = {
                Text(
                    text = when {
                        isOnlyActiveMember ->
                            "You are the only active member in \"${group.name}\". Leaving will permanently delete this group and revoke its invite links."
                        nextAdminCandidate != null ->
                            "Are you sure you want to leave \"${group.name}\"? Admin role will automatically transfer to ${nextAdminCandidate.displayName} (the earliest member to join)."
                        else ->
                            "Are you sure you want to leave \"${group.name}\"? All balances are settled. You will need a new invite link to rejoin later."
                    },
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
                                val res = api.leaveGroup(groupId)
                                cacheStore.removeGroup(groupId)
                                leaveConfirmOpen = false
                                when {
                                    res.groupDeleted ->
                                        toast.show("Group deleted", "You were the last member, so \"${group.name}\" was deleted.", ToastKind.INFO)
                                    !res.promotedAdminName.isNullOrBlank() ->
                                        toast.show("Left group", "You left \"${group.name}\". ${res.promotedAdminName} is now the group admin.", ToastKind.INFO)
                                    else ->
                                        toast.show("Left group", "You left \"${group.name}\".", ToastKind.INFO)
                                }
                                onGroupRemoved()
                            } catch (e: Exception) {
                                toast.show("Cannot leave group", e.message ?: "Please try again.", ToastKind.ERROR)
                            } finally {
                                leavingGroup = false
                            }
                        }
                    },
                ) {
                    Text(
                        text = when {
                            leavingGroup -> "Leaving..."
                            isOnlyActiveMember -> "Leave & Delete"
                            else -> "Leave Group"
                        },
                        fontWeight = FontWeight.Bold,
                    )
                }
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
private fun SettingsReadOnlyRow(
    label: String,
    value: String,
) {
    val hk = LocalHisaabColors.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 13.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(label, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = hk.inkMuted)
        Text(value, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = hk.inkPrimary)
    }
}
