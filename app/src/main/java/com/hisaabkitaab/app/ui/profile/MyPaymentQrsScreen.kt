package com.hisaabkitaab.app.ui.profile

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.hisaabkitaab.app.core.media.CompressedCoverImage
import com.hisaabkitaab.app.data.local.LocalCacheStore
import com.hisaabkitaab.app.data.model.PaymentQrDto
import com.hisaabkitaab.app.data.model.UserDto
import com.hisaabkitaab.app.data.remote.ApiClient
import com.hisaabkitaab.app.ui.components.LocalToastController
import com.hisaabkitaab.app.ui.components.MemberAvatar
import com.hisaabkitaab.app.ui.components.NepalBankPickerDialog
import com.hisaabkitaab.app.ui.components.OfflineModeBanner
import com.hisaabkitaab.app.ui.components.PaymentMethodLogo
import com.hisaabkitaab.app.ui.components.ProfilePhotoCropDialog
import com.hisaabkitaab.app.ui.components.QrCropDialog
import com.hisaabkitaab.app.ui.components.ToastKind
import com.hisaabkitaab.app.ui.theme.HisaabSizes
import com.hisaabkitaab.app.ui.theme.LocalHisaabColors
import com.hisaabkitaab.app.ui.theme.LocalIsOnline
import kotlinx.coroutines.launch

private data class QrPlatformSpec(
    val id: String,
    val label: String,
    val emptyHint: String,
)

private val QR_PLATFORMS = listOf(
    QrPlatformSpec(
        id = "ESEWA",
        label = "eSewa",
        emptyHint = "No QR added",
    ),
    QrPlatformSpec(
        id = "KHALTI",
        label = "Khalti by IME",
        emptyHint = "No QR added",
    ),
    QrPlatformSpec(
        id = "BANK",
        label = "Bank Transfer",
        emptyHint = "Fonepay / ConnectIPS QR",
    ),
)

private val PHONE_REGEX = Regex("^[+]?[0-9\\s\\-()]{7,20}$")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MyPaymentQrsScreen(
    api: ApiClient,
    cacheStore: LocalCacheStore,
    user: UserDto,
    onUserUpdated: (UserDto) -> Unit,
    onBack: () -> Unit,
) {
    val hk = LocalHisaabColors.current
    val isOnline = LocalIsOnline.current
    val toast = LocalToastController.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    // Profile photo & phone number state
    var pendingAvatarUri by remember { mutableStateOf<Uri?>(null) }
    var savingAvatar by remember { mutableStateOf(false) }
    var avatarOptionsOpen by remember { mutableStateOf(false) }
    var confirmRemoveAvatar by remember { mutableStateOf(false) }
    var phoneInput by remember(user.phoneNumber) { mutableStateOf(user.phoneNumber.orEmpty()) }
    var editPhoneDialogOpen by remember { mutableStateOf(false) }
    var savingPhone by remember { mutableStateOf(false) }
    var phoneError by remember { mutableStateOf<String?>(null) }

    // Payment QR & Nepal Bank state
    val cachedQrs = remember { cacheStore.getMyPaymentQrs() }
    var qrsByMethod by remember {
        mutableStateOf((cachedQrs ?: emptyList()).associateBy { it.method.uppercase() })
    }
    var selectedBankName by remember {
        mutableStateOf(
            cachedQrs?.firstOrNull { it.method.equals("BANK", ignoreCase = true) }?.bankName.orEmpty()
        )
    }
    var bankPickerOpen by remember { mutableStateOf(false) }
    var savingBankName by remember { mutableStateOf(false) }
    var qrBytesByMethod by remember {
        mutableStateOf(
            QR_PLATFORMS.mapNotNull { spec ->
                cacheStore.getQrImageBytes("my_${spec.id}")?.let { spec.id to it }
            }.toMap()
        )
    }
    var loading by remember { mutableStateOf(cachedQrs == null) }
    var uploadingMethod by remember { mutableStateOf<String?>(null) }
    var removingMethod by remember { mutableStateOf<String?>(null) }
    var pendingPickMethod by remember { mutableStateOf<String?>(null) }
    var pendingCrop by remember { mutableStateOf<Pair<QrPlatformSpec, Uri>?>(null) }
    var confirmRemoveSpec by remember { mutableStateOf<QrPlatformSpec?>(null) }
    var previewSpecAndModel by remember { mutableStateOf<Triple<QrPlatformSpec, Any, String?>?>(null) }

    fun requireOnline(action: String): Boolean {
        if (isOnline) return true
        toast.show(
            title = "Offline mode",
            body = "Connect to the internet to $action.",
            kind = ToastKind.INFO,
        )
        return false
    }

    fun refreshQrs() {
        if (!isOnline) {
            loading = false
            return
        }
        scope.launch {
            try {
                val res = api.listMyPaymentQrs()
                val updatedMap = res.qrs.associateBy { it.method.uppercase() }
                qrsByMethod = updatedMap
                selectedBankName = updatedMap["BANK"]?.bankName.orEmpty()
                cacheStore.saveMyPaymentQrs(res.qrs)
                for (qr in res.qrs) {
                    val m = qr.method.uppercase()
                    val bytes = cacheStore.ensureQrImageCached(api, "my_$m", qr.updatedAt, qr.qrUrl)
                    if (bytes != null) {
                        qrBytesByMethod = qrBytesByMethod + (m to bytes)
                    }
                }
                for (spec in QR_PLATFORMS) {
                    if (!updatedMap.containsKey(spec.id)) {
                        cacheStore.removeQrImage("my_${spec.id}")
                        qrBytesByMethod = qrBytesByMethod - spec.id
                    }
                }
            } catch (_: Exception) {
                // Keep cached state if offline/transient error
            } finally {
                loading = false
            }
        }
    }

    LaunchedEffect(isOnline) {
        if (isOnline) refreshQrs() else loading = false
    }

    fun uploadCroppedAvatar(compressed: CompressedCoverImage) {
        if (!requireOnline("update your profile photo")) return
        savingAvatar = true
        scope.launch {
            try {
                val res = api.uploadMyAvatar(compressed.bytes, compressed.mimeType)
                onUserUpdated(user.copy(avatarUrl = res.avatarUrl))
                toast.show(
                    title = "Profile photo updated",
                    kind = ToastKind.SUCCESS,
                )
            } catch (e: Exception) {
                toast.show(
                    title = "Upload failed",
                    body = e.message ?: "Could not update profile photo.",
                    kind = ToastKind.ERROR,
                )
            } finally {
                savingAvatar = false
            }
        }
    }

    fun savePhoneNumber() {
        val trimmed = phoneInput.trim()
        phoneError = null
        if (!requireOnline("save your phone number")) return
        if (trimmed.isNotEmpty() && !PHONE_REGEX.matches(trimmed)) {
            phoneError = "Enter a valid phone number (e.g. 98XXXXXXXX)"
            return
        }
        savingPhone = true
        scope.launch {
            try {
                val res = api.updateProfile(trimmed.ifEmpty { null })
                onUserUpdated(res.user)
                editPhoneDialogOpen = false
                toast.show(
                    title = if (trimmed.isNotEmpty()) "Phone number saved" else "Phone number cleared",
                    kind = ToastKind.SUCCESS,
                )
            } catch (e: Exception) {
                val msg = e.message ?: "Could not save phone number."
                phoneError = msg
                toast.show("Save failed", msg, ToastKind.ERROR)
            } finally {
                savingPhone = false
            }
        }
    }

    fun handleBankSelected(nextBank: String) {
        selectedBankName = nextBank
        val existingBankQr = qrsByMethod["BANK"]
        if (existingBankQr != null) {
            if (!requireOnline("save your bank name")) {
                selectedBankName = existingBankQr.bankName.orEmpty()
                return
            }
            savingBankName = true
            scope.launch {
                try {
                    val res = api.updateMyBankQrMeta(nextBank.trim().ifEmpty { null })
                    val updatedMap = qrsByMethod + ("BANK" to res.qr)
                    qrsByMethod = updatedMap
                    cacheStore.saveMyPaymentQrs(updatedMap.values.toList())
                    toast.show(
                        title = if (nextBank.isNotBlank()) "Bank updated" else "Bank cleared",
                        body = nextBank.takeIf { it.isNotBlank() },
                        kind = ToastKind.SUCCESS,
                    )
                } catch (e: Exception) {
                    selectedBankName = existingBankQr.bankName.orEmpty()
                    toast.show(
                        title = "Could not save bank name",
                        body = e.message ?: "Please try again.",
                        kind = ToastKind.ERROR,
                    )
                } finally {
                    savingBankName = false
                }
            }
        }
    }

    fun uploadCroppedQr(spec: QrPlatformSpec, compressed: CompressedCoverImage) {
        if (!requireOnline("upload your ${spec.label} QR")) return
        uploadingMethod = spec.id
        scope.launch {
            try {
                val isBank = spec.id == "BANK"
                val res = api.uploadMyPaymentQr(
                    method = spec.id,
                    bytes = compressed.bytes,
                    contentType = compressed.mimeType,
                    bankName = if (isBank) selectedBankName.trim().ifEmpty { null } else null,
                    includeBankName = isBank,
                )
                val updatedMap = qrsByMethod + (spec.id to res.qr)
                qrsByMethod = updatedMap
                if (isBank) {
                    selectedBankName = res.qr.bankName.orEmpty()
                }
                qrBytesByMethod = qrBytesByMethod + (spec.id to compressed.bytes)
                cacheStore.saveMyPaymentQrs(updatedMap.values.toList())
                cacheStore.saveQrImageBytes("my_${spec.id}", res.qr.updatedAt, compressed.bytes)
                toast.show(
                    title = "${spec.label} QR saved",
                    body = "Friends can now scan it during Settle Up.",
                    kind = ToastKind.SUCCESS,
                )
            } catch (e: Exception) {
                toast.show(
                    title = "Upload failed",
                    body = e.message ?: "Could not upload ${spec.label} QR.",
                    kind = ToastKind.ERROR,
                )
            } finally {
                uploadingMethod = null
            }
        }
    }

    val avatarPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri != null) {
            pendingAvatarUri = uri
        }
    }

    val qrPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        val method = pendingPickMethod
        pendingPickMethod = null
        if (uri != null && method != null) {
            val spec = QR_PLATFORMS.firstOrNull { it.id == method }
            if (spec != null) {
                pendingCrop = spec to uri
            }
        }
    }

    fun onAvatarTapped() {
        if (savingAvatar || !requireOnline("update your profile photo")) return
        if (user.avatarUrl.isNullOrBlank()) {
            avatarPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        } else {
            avatarOptionsOpen = true
        }
    }

    val anyBusy = uploadingMethod != null || removingMethod != null
    val uploadedCount = QR_PLATFORMS.count { qrsByMethod.containsKey(it.id) }
    val phoneChanged = phoneInput.trim() != user.phoneNumber.orEmpty().trim()

    Box(modifier = Modifier.fillMaxSize()) {
    Scaffold(
        containerColor = hk.canvas,
        topBar = {
            Column {
                Surface(color = hk.cardAlt, shadowElevation = 1.dp) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .statusBarsPadding()
                            .padding(horizontal = 8.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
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
                        Text(
                            text = "Profile",
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 18.sp,
                            color = hk.inkPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                OfflineModeBanner(isOnline = isOnline)
            }
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            // Branded Profile Hero Card (Profile photo on top, Name, Email & Contact Number centered below)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(24.dp))
                    .background(
                        Brush.linearGradient(
                            listOf(Color(0xFF981926), Color(0xFF6D101A), Color(0xFF3D070E))
                        )
                    )
                    .border(
                        1.dp,
                        Color(0xFFF6D277).copy(alpha = 0.4f),
                        RoundedCornerShape(24.dp),
                    )
                    .padding(horizontal = 20.dp, vertical = 22.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Box(
                    modifier = Modifier.clickable(enabled = !savingAvatar) { onAvatarTapped() },
                ) {
                    MemberAvatar(
                        name = user.name,
                        avatarUrl = user.avatarUrl,
                        size = 86.dp,
                        ringColor = Color(0xFFF6D277),
                    )
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .size(28.dp)
                            .clip(CircleShape)
                            .background(Color(0xFFF6D277))
                            .border(2.dp, Color(0xFF5A0B14), CircleShape),
                    ) {
                        if (savingAvatar) {
                            CircularProgressIndicator(
                                color = Color(0xFF3D070E),
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(14.dp),
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.CameraAlt,
                                contentDescription = "Change profile photo",
                                tint = Color(0xFF3D070E),
                                modifier = Modifier.size(15.dp),
                            )
                        }
                    }
                }

                Spacer(Modifier.height(4.dp))

                Text(
                    text = user.name,
                    color = Color.White,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 19.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = user.email,
                    color = Color.White.copy(alpha = 0.85f),
                    fontSize = 13.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )

                val savedPhone = user.phoneNumber?.takeIf { it.isNotBlank() }
                Surface(
                    onClick = {
                        if (requireOnline("update your phone number")) {
                            phoneInput = user.phoneNumber.orEmpty()
                            phoneError = null
                            editPhoneDialogOpen = true
                        }
                    },
                    color = Color.White.copy(alpha = 0.12f),
                    shape = RoundedCornerShape(999.dp),
                    border = BorderStroke(1.dp, Color(0xFFF6D277).copy(alpha = 0.35f)),
                    modifier = Modifier.padding(top = 4.dp),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 13.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Phone,
                            contentDescription = null,
                            tint = Color(0xFFF6D277),
                            modifier = Modifier.size(14.dp),
                        )
                        Text(
                            text = savedPhone ?: "Add phone number",
                            color = if (savedPhone != null) Color(0xFFF6D277) else Color.White.copy(alpha = 0.9f),
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Icon(
                            imageVector = if (savedPhone != null) Icons.Rounded.Edit else Icons.Rounded.Add,
                            contentDescription = if (savedPhone != null) "Edit phone number" else "Add phone number",
                            tint = Color.White.copy(alpha = 0.8f),
                            modifier = Modifier.size(13.5.dp),
                        )
                    }
                }
            }

            // Payment QRs Section
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Payment QRs",
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 17.sp,
                        color = hk.inkPrimary,
                    )
                    Text(
                        text = "$uploadedCount of ${QR_PLATFORMS.size} added",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = hk.inkMuted,
                    )
                }

                if (loading) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 32.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator(color = hk.crimson, strokeWidth = 2.5.dp)
                    }
                } else {
                    QR_PLATFORMS.forEach { spec ->
                        val qrDto: PaymentQrDto? = qrsByMethod[spec.id]
                        val resolvedUrl = remember(qrDto?.qrUrl) { api.resolveAssetUrl(qrDto?.qrUrl) }
                        val cachedBytes = qrBytesByMethod[spec.id]
                        val qrImageModel: Any? = cachedBytes ?: resolvedUrl
                        val isUploadingThis = uploadingMethod == spec.id
                        val isRemovingThis = removingMethod == spec.id
                        val isBank = spec.id == "BANK"
                        val activeBankName = if (isBank) {
                            selectedBankName.takeIf { it.isNotBlank() } ?: qrDto?.bankName
                        } else null

                        Surface(
                            color = hk.card,
                            shape = RoundedCornerShape(20.dp),
                            border = BorderStroke(1.dp, hk.border),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(15.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier
                                            .size(42.dp)
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(hk.cardAlt)
                                            .border(1.dp, hk.border.copy(alpha = 0.7f), RoundedCornerShape(12.dp)),
                                    ) {
                                        PaymentMethodLogo(
                                            method = spec.id,
                                            bankName = activeBankName,
                                            size = 28.dp,
                                        )
                                    }

                                    Column(
                                        Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(3.dp),
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(7.dp),
                                        ) {
                                            Text(
                                                text = spec.label,
                                                fontWeight = FontWeight.ExtraBold,
                                                fontSize = 15.sp,
                                                color = hk.inkPrimary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            if (qrDto != null) {
                                                Icon(
                                                    imageVector = Icons.Rounded.CheckCircle,
                                                    contentDescription = "Saved",
                                                    tint = hk.settledText,
                                                    modifier = Modifier.size(16.dp),
                                                )
                                            }
                                        }
                                        if (qrDto == null) {
                                            Text(
                                                text = spec.emptyHint,
                                                fontSize = 12.sp,
                                                color = hk.inkMuted,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                    }

                                    if (qrImageModel != null) {
                                        val thumbReq = remember(qrImageModel) {
                                            ImageRequest.Builder(context)
                                                .data(qrImageModel)
                                                .crossfade(false)
                                                .build()
                                        }
                                        Box(
                                            contentAlignment = Alignment.Center,
                                            modifier = Modifier
                                                .size(56.dp)
                                                .clip(RoundedCornerShape(12.dp))
                                                .background(Color.White)
                                                .border(1.dp, hk.border, RoundedCornerShape(12.dp))
                                                .clickable {
                                                    previewSpecAndModel = Triple(spec, qrImageModel, activeBankName)
                                                }
                                                .padding(4.dp),
                                        ) {
                                            AsyncImage(
                                                model = thumbReq,
                                                contentDescription = "${spec.label} QR preview",
                                                contentScale = ContentScale.Fit,
                                                modifier = Modifier.fillMaxSize(),
                                            )
                                            if (isUploadingThis || isRemovingThis) {
                                                Box(
                                                    modifier = Modifier
                                                        .fillMaxSize()
                                                        .background(Color.Black.copy(alpha = 0.48f)),
                                                    contentAlignment = Alignment.Center,
                                                ) {
                                                    CircularProgressIndicator(
                                                        color = Color.White,
                                                        strokeWidth = 2.dp,
                                                        modifier = Modifier.size(18.dp),
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }

                                // Compact Nepal Bank Picker inside Bank Transfer Card (single source of truth)
                                if (isBank) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(hk.cardAlt)
                                            .border(1.dp, hk.border, RoundedCornerShape(12.dp))
                                            .clickable(enabled = !savingBankName && !anyBusy) {
                                                bankPickerOpen = true
                                            }
                                            .padding(horizontal = 12.dp, vertical = 10.dp),
                                    ) {
                                        PaymentMethodLogo(
                                            method = "BANK",
                                            bankName = activeBankName,
                                            size = 22.dp,
                                        )
                                        Text(
                                            text = activeBankName ?: "Select bank (optional)",
                                            fontSize = 13.sp,
                                            fontWeight = if (!activeBankName.isNullOrBlank()) FontWeight.Bold else FontWeight.Medium,
                                            color = if (!activeBankName.isNullOrBlank()) hk.inkPrimary else hk.inkMuted,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f),
                                        )
                                        if (savingBankName) {
                                            CircularProgressIndicator(
                                                color = hk.crimsonText,
                                                strokeWidth = 2.dp,
                                                modifier = Modifier.size(15.dp),
                                            )
                                        } else {
                                            Icon(
                                                imageVector = Icons.Rounded.KeyboardArrowDown,
                                                contentDescription = "Choose bank",
                                                tint = hk.inkSecondary,
                                                modifier = Modifier.size(19.dp),
                                            )
                                        }
                                    }
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    OutlinedButton(
                                        enabled = !anyBusy,
                                        onClick = {
                                            if (requireOnline("upload your ${spec.label} QR")) {
                                                pendingPickMethod = spec.id
                                                qrPicker.launch(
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
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(42.dp),
                                    ) {
                                        if (isUploadingThis) {
                                            CircularProgressIndicator(
                                                color = hk.crimsonText,
                                                strokeWidth = 2.dp,
                                                modifier = Modifier.size(15.dp),
                                            )
                                            Spacer(Modifier.width(8.dp))
                                            Text(
                                                text = "Uploading...",
                                                fontSize = 12.5.sp,
                                                fontWeight = FontWeight.Bold,
                                            )
                                        } else {
                                            Icon(
                                                if (qrDto != null) Icons.Rounded.Upload else Icons.Rounded.QrCode2,
                                                contentDescription = null,
                                                tint = hk.crimsonText,
                                                modifier = Modifier.size(16.dp),
                                            )
                                            Spacer(Modifier.width(6.dp))
                                            Text(
                                                text = if (qrDto != null) "Replace QR" else "Upload QR",
                                                fontSize = 12.5.sp,
                                                fontWeight = FontWeight.Bold,
                                            )
                                        }
                                    }

                                    if (qrDto != null) {
                                        OutlinedButton(
                                            enabled = !anyBusy,
                                            onClick = {
                                                if (requireOnline("remove your ${spec.label} QR")) {
                                                    confirmRemoveSpec = spec
                                                }
                                            },
                                            modifier = Modifier.size(42.dp),
                                            shape = RoundedCornerShape(12.dp),
                                            border = BorderStroke(1.dp, hk.crimsonText.copy(alpha = 0.35f)),
                                            colors = ButtonDefaults.outlinedButtonColors(
                                                containerColor = hk.crimsonSoft,
                                                contentColor = hk.crimsonText,
                                                disabledContainerColor = hk.cardAlt,
                                                disabledContentColor = hk.inkMuted,
                                            ),
                                            contentPadding = PaddingValues(0.dp),
                                        ) {
                                            if (isRemovingThis) {
                                                CircularProgressIndicator(
                                                    color = hk.crimsonText,
                                                    strokeWidth = 2.dp,
                                                    modifier = Modifier.size(16.dp),
                                                )
                                            } else {
                                                Icon(
                                                    Icons.Rounded.DeleteOutline,
                                                    contentDescription = "Remove ${spec.label} QR",
                                                    modifier = Modifier.size(19.dp),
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
    }

    // Edit Phone Number Dialog (keeps Profile screen clean with zero duplicate phone card)
    if (editPhoneDialogOpen) {
        AlertDialog(
            onDismissRequest = { if (!savingPhone) editPhoneDialogOpen = false },
            containerColor = hk.card,
            title = {
                Text(
                    text = if (user.phoneNumber.isNullOrBlank()) "Add Phone Number" else "Edit Phone Number",
                    fontWeight = FontWeight.ExtraBold,
                    color = hk.inkPrimary,
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = phoneInput,
                        onValueChange = {
                            if (it.length <= 25) {
                                phoneInput = it
                                phoneError = null
                            }
                        },
                        placeholder = {
                            Text("98XXXXXXXX", fontSize = 13.5.sp, color = hk.inkMuted)
                        },
                        leadingIcon = {
                            Icon(
                                Icons.Rounded.Phone,
                                contentDescription = null,
                                tint = hk.inkMuted,
                                modifier = Modifier.size(18.dp),
                            )
                        },
                        trailingIcon = if (phoneInput.isNotEmpty()) {
                            {
                                IconButton(onClick = {
                                    phoneInput = ""
                                    phoneError = null
                                }) {
                                    Icon(
                                        Icons.Rounded.Close,
                                        contentDescription = "Clear phone number",
                                        tint = hk.inkMuted,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                        } else null,
                        singleLine = true,
                        isError = phoneError != null,
                        enabled = !savingPhone,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                        shape = RoundedCornerShape(12.dp),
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
                    if (phoneError != null) {
                        Text(
                            text = phoneError!!,
                            fontSize = 11.5.sp,
                            color = hk.crimsonText,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = !savingPhone && phoneChanged,
                    onClick = { savePhoneNumber() },
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = hk.crimson,
                        contentColor = Color.White,
                    ),
                ) {
                    Text(if (savingPhone) "Saving..." else "Save", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(
                    enabled = !savingPhone,
                    onClick = { editPhoneDialogOpen = false },
                ) {
                    Text("Cancel", color = hk.inkSecondary, fontWeight = FontWeight.SemiBold)
                }
            },
        )
    }

    // Minimal Bottom Sheet for Profile Photo Actions (when photo already exists)
    if (avatarOptionsOpen) {
        ModalBottomSheet(
            onDismissRequest = { avatarOptionsOpen = false },
            containerColor = hk.card,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 18.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = "Profile Photo",
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 16.sp,
                    color = hk.inkPrimary,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
                )
                Surface(
                    onClick = {
                        avatarOptionsOpen = false
                        avatarPicker.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                    color = hk.cardAlt,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, hk.border),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 13.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Icon(Icons.Rounded.PhotoLibrary, null, tint = hk.crimsonText, modifier = Modifier.size(20.dp))
                        Text("Change Photo", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = hk.inkPrimary)
                    }
                }
                Surface(
                    onClick = {
                        avatarOptionsOpen = false
                        confirmRemoveAvatar = true
                    },
                    color = hk.crimsonSoft,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, hk.crimson.copy(alpha = 0.25f)),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 13.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Icon(Icons.Rounded.DeleteOutline, null, tint = hk.crimsonText, modifier = Modifier.size(20.dp))
                        Text("Remove Photo", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = hk.crimsonText)
                    }
                }
            }
        }
    }

    // Searchable Nepal Bank Picker Dialog
    if (bankPickerOpen) {
        NepalBankPickerDialog(
            selectedBank = selectedBankName,
            onSelect = { handleBankSelected(it) },
            onDismiss = { bankPickerOpen = false },
        )
    }

    // Circular Profile Photo Cropper (compressed WebP)
    val avatarUri = pendingAvatarUri
    if (avatarUri != null) {
        ProfilePhotoCropDialog(
            imageUri = avatarUri,
            onDismiss = { pendingAvatarUri = null },
            onCropped = { compressed ->
                pendingAvatarUri = null
                uploadCroppedAvatar(compressed)
            },
        )
    }

    // Remove Profile Photo Confirmation
    if (confirmRemoveAvatar) {
        AlertDialog(
            onDismissRequest = { if (!savingAvatar) confirmRemoveAvatar = false },
            containerColor = hk.card,
            title = {
                Text("Remove profile photo?", fontWeight = FontWeight.Bold, color = hk.inkPrimary)
            },
            text = {
                Text(
                    "Your initials will be shown until you upload a new profile photo.",
                    color = hk.inkSecondary,
                    fontSize = 13.sp,
                    lineHeight = 19.sp,
                )
            },
            confirmButton = {
                Button(
                    enabled = !savingAvatar,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = hk.crimson,
                        contentColor = Color.White,
                    ),
                    shape = RoundedCornerShape(10.dp),
                    onClick = {
                        savingAvatar = true
                        scope.launch {
                            try {
                                api.deleteMyAvatar()
                                onUserUpdated(user.copy(avatarUrl = null))
                                confirmRemoveAvatar = false
                                toast.show("Profile photo removed", kind = ToastKind.INFO)
                            } catch (e: Exception) {
                                toast.show(
                                    "Could not remove photo",
                                    e.message ?: "Please try again.",
                                    ToastKind.ERROR,
                                )
                            } finally {
                                savingAvatar = false
                            }
                        }
                    },
                ) {
                    Text(if (savingAvatar) "Removing..." else "Remove", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(
                    enabled = !savingAvatar,
                    onClick = { confirmRemoveAvatar = false },
                ) {
                    Text("Cancel", color = hk.inkSecondary, fontWeight = FontWeight.SemiBold)
                }
            },
        )
    }

    // Interactive 1:1 Square QR Cropper
    val cropTarget = pendingCrop
    if (cropTarget != null) {
        val (spec, uri) = cropTarget
        QrCropDialog(
            imageUri = uri,
            platformLabel = spec.label,
            confirmLabel = "Upload QR",
            onDismiss = { pendingCrop = null },
            onCropped = { compressed ->
                pendingCrop = null
                uploadCroppedQr(spec, compressed)
            },
        )
    }

    // Full-Screen White-Backed QR Viewer (works online & offline)
    val preview = previewSpecAndModel
    if (preview != null) {
        val (spec, model, bankName) = preview
        Dialog(
            onDismissRequest = { previewSpecAndModel = null },
            properties = DialogProperties(usePlatformDefaultWidth = false),
        ) {
            BoxWithConstraints(
                modifier = Modifier
                    .widthIn(max = 400.dp)
                    .fillMaxWidth(0.92f),
            ) {
                Surface(
                    color = hk.card,
                    shape = RoundedCornerShape(24.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = maxHeight * 0.88f)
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
                        PaymentMethodLogo(method = spec.id, bankName = bankName, size = 24.dp)
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = "${spec.label} QR",
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 16.sp,
                                color = hk.inkPrimary,
                            )
                            if (!bankName.isNullOrBlank()) {
                                Text(
                                    text = bankName,
                                    fontSize = 12.sp,
                                    color = hk.inkSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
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
                            contentDescription = "${spec.label} full QR",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 220.dp, max = 380.dp),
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
                            onClick = { previewSpecAndModel = null },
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
    }

    // Remove QR Confirmation Dialog
    val removingSpec = confirmRemoveSpec
    if (removingSpec != null) {
        AlertDialog(
            onDismissRequest = { if (removingMethod == null) confirmRemoveSpec = null },
            containerColor = hk.card,
            title = {
                Text(
                    "Remove ${removingSpec.label} QR?",
                    fontWeight = FontWeight.Bold,
                    color = hk.inkPrimary,
                )
            },
            text = {
                Text(
                    "Friends will no longer see your ${removingSpec.label} QR during Settle Up until you upload it again.",
                    color = hk.inkSecondary,
                    fontSize = 13.sp,
                    lineHeight = 19.sp,
                )
            },
            confirmButton = {
                Button(
                    enabled = removingMethod == null,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = hk.crimson,
                        contentColor = Color.White,
                    ),
                    shape = RoundedCornerShape(10.dp),
                    onClick = {
                        val methodId = removingSpec.id
                        removingMethod = methodId
                        scope.launch {
                            try {
                                api.deleteMyPaymentQr(methodId)
                                val updatedMap = qrsByMethod - methodId
                                qrsByMethod = updatedMap
                                qrBytesByMethod = qrBytesByMethod - methodId
                                if (methodId == "BANK") {
                                    selectedBankName = ""
                                }
                                cacheStore.saveMyPaymentQrs(updatedMap.values.toList())
                                cacheStore.removeQrImage("my_$methodId")
                                confirmRemoveSpec = null
                                toast.show("${removingSpec.label} QR removed", kind = ToastKind.INFO)
                            } catch (e: Exception) {
                                toast.show(
                                    "Could not remove QR",
                                    e.message ?: "Please try again.",
                                    ToastKind.ERROR,
                                )
                            } finally {
                                removingMethod = null
                            }
                        }
                    },
                ) {
                    Text(if (removingMethod != null) "Removing..." else "Remove", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(
                    enabled = removingMethod == null,
                    onClick = { confirmRemoveSpec = null },
                ) {
                    Text("Cancel", color = hk.inkSecondary, fontWeight = FontWeight.SemiBold)
                }
            },
        )
    }
    }
}
