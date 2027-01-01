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
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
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
import com.hisaabkitaab.app.ui.theme.HisaabColors
import com.hisaabkitaab.app.ui.theme.HisaabSizes
import com.hisaabkitaab.app.ui.theme.LocalHisaabColors
import com.hisaabkitaab.app.ui.theme.LocalIsOnline
import kotlinx.coroutines.launch
import kotlin.math.max
import kotlin.math.roundToInt

private data class QrPlatformSpec(
    val id: String,
    val label: String,
    val subtitle: String,
    val outline: (HisaabColors) -> Color,
)

private val QR_PLATFORMS = listOf(
    QrPlatformSpec(
        id = "ESEWA",
        label = "eSewa",
        subtitle = "Upload your eSewa receive QR",
        outline = { lerp(Color(0xFF287719), Color(0xFF77D957), it.darkProgress) },
    ),
    QrPlatformSpec(
        id = "KHALTI",
        label = "Khalti by IME",
        subtitle = "Upload your Khalti by IME receive QR",
        outline = { it.crimsonText },
    ),
    QrPlatformSpec(
        id = "BANK",
        label = "Bank Transfer",
        subtitle = "Fonepay / Mobile Banking / ConnectIPS QR",
        outline = { lerp(Color(0xFF1D4ED8), Color(0xFF82AEFF), it.darkProgress) },
    ),
)

private val PHONE_REGEX = Regex("^[+]?[0-9\\s\\-()]{7,20}$")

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
    var confirmRemoveAvatar by remember { mutableStateOf(false) }
    var phoneInput by remember(user.phoneNumber) { mutableStateOf(user.phoneNumber.orEmpty()) }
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
                val kb = max(1, (res.sizeBytes / 1024f).roundToInt())
                toast.show(
                    title = "Profile photo updated!",
                    body = "Compressed to $kb KB.",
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
            phoneError = "Enter a valid phone number (e.g. 98XXXXXXXX or +977 98XXXXXXXX)"
            return
        }
        savingPhone = true
        scope.launch {
            try {
                val res = api.updateProfile(trimmed.ifEmpty { null })
                onUserUpdated(res.user)
                toast.show(
                    title = if (trimmed.isNotEmpty()) "Phone number saved!" else "Phone number cleared",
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
                        title = if (nextBank.isNotBlank()) "Bank updated!" else "Bank cleared",
                        body = nextBank.takeIf { it.isNotBlank() }?.let { "Bank QR set to $it." },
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
                    title = "${spec.label} QR saved!",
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

    val anyBusy = uploadingMethod != null || removingMethod != null
    val uploadedCount = QR_PLATFORMS.count { qrsByMethod.containsKey(it.id) }
    val phoneChanged = phoneInput.trim() != user.phoneNumber.orEmpty().trim()

    Scaffold(
        containerColor = hk.canvas,
        topBar = {
            Column {
                Surface(color = hk.cardAlt, shadowElevation = 0.dp) {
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
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = "Profile",
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 18.sp,
                                color = hk.inkPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = "$uploadedCount of ${QR_PLATFORMS.size} payment QRs ready",
                                fontSize = 12.sp,
                                color = hk.inkSecondary,
                            )
                        }
                    }
                }
                HorizontalDivider(color = hk.border.copy(alpha = 0.5f))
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
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // Branded Profile Hero Banner with Photo Update
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = Color.Transparent,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .background(
                        Brush.linearGradient(
                            listOf(Color(0xFF981926), Color(0xFF6B101A), Color(0xFF3A060D))
                        )
                    ),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .clickable(enabled = !savingAvatar) {
                                    if (requireOnline("update your profile photo")) {
                                        avatarPicker.launch(
                                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                        )
                                    }
                                },
                        ) {
                            MemberAvatar(
                                name = user.name,
                                avatarUrl = user.avatarUrl,
                                size = 66.dp,
                                ringColor = Color(0xFFF6D277),
                            )
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .size(24.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xFFF6D277))
                                    .border(2.dp, Color(0xFF6B101A), CircleShape),
                            ) {
                                if (savingAvatar) {
                                    CircularProgressIndicator(
                                        color = Color(0xFF3A060D),
                                        strokeWidth = 2.dp,
                                        modifier = Modifier.size(12.dp),
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.Rounded.CameraAlt,
                                        contentDescription = "Change photo",
                                        tint = Color(0xFF3A060D),
                                        modifier = Modifier.size(13.dp),
                                    )
                                }
                            }
                        }

                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = user.name,
                                color = Color.White,
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 17.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = user.email,
                                color = Color.White.copy(alpha = 0.85f),
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            val savedPhone = user.phoneNumber?.takeIf { it.isNotBlank() }
                            if (savedPhone != null) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    modifier = Modifier.padding(top = 2.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Phone,
                                        contentDescription = null,
                                        tint = Color(0xFFF6D277),
                                        modifier = Modifier.size(13.dp),
                                    )
                                    Text(
                                        text = savedPhone,
                                        color = Color(0xFFF6D277),
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                    )
                                }
                            }
                        }
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Surface(
                            onClick = {
                                if (!savingAvatar && requireOnline("update your profile photo")) {
                                    avatarPicker.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                    )
                                }
                            },
                            color = Color.White.copy(alpha = 0.16f),
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.25f)),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                            ) {
                                Icon(
                                    Icons.Rounded.Upload,
                                    contentDescription = null,
                                    tint = Color(0xFFF6D277),
                                    modifier = Modifier.size(15.dp),
                                )
                                Text(
                                    text = if (savingAvatar) "Updating..." else "Change Photo",
                                    color = Color.White,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                        }

                        if (!user.avatarUrl.isNullOrBlank()) {
                            Surface(
                                onClick = {
                                    if (!savingAvatar && requireOnline("remove your profile photo")) {
                                        confirmRemoveAvatar = true
                                    }
                                },
                                color = Color.Black.copy(alpha = 0.22f),
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.18f)),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                                    modifier = Modifier.padding(horizontal = 11.dp, vertical = 7.dp),
                                ) {
                                    Icon(
                                        Icons.Rounded.DeleteOutline,
                                        contentDescription = null,
                                        tint = Color.White.copy(alpha = 0.9f),
                                        modifier = Modifier.size(15.dp),
                                    )
                                    Text(
                                        text = "Remove",
                                        color = Color.White.copy(alpha = 0.92f),
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Profile Details Section (Phone Number)
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        Icons.Rounded.Person,
                        contentDescription = null,
                        tint = hk.crimsonText,
                        modifier = Modifier.size(20.dp),
                    )
                    Text(
                        text = "Profile Details",
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 15.5.sp,
                        color = hk.inkPrimary,
                    )
                }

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
                        Text(
                            text = "Phone Number",
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = hk.inkPrimary,
                        )
                        OutlinedTextField(
                            value = phoneInput,
                            onValueChange = {
                                if (it.length <= 25) {
                                    phoneInput = it
                                    phoneError = null
                                }
                            },
                            placeholder = {
                                Text(
                                    "e.g. 98XXXXXXXX or +977 98XXXXXXXX",
                                    fontSize = 13.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    Icons.Rounded.Phone,
                                    contentDescription = null,
                                    tint = hk.inkMuted,
                                    modifier = Modifier.size(18.dp),
                                )
                            },
                            singleLine = true,
                            isError = phoneError != null,
                            enabled = !savingPhone && isOnline,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                            shape = RoundedCornerShape(13.dp),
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
                        Button(
                            enabled = !savingPhone && phoneChanged && isOnline,
                            onClick = { savePhoneNumber() },
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = hk.crimson,
                                contentColor = Color.White,
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(42.dp),
                        ) {
                            if (savingPhone) {
                                CircularProgressIndicator(
                                    color = Color.White,
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.size(15.dp),
                                )
                                Spacer(Modifier.width(8.dp))
                                Text("Saving...", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            } else {
                                Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Save Number", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            }
                        }
                    }
                }
            }

            // My Payment QRs Section
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    Icons.Rounded.QrCode2,
                    contentDescription = null,
                    tint = hk.crimsonText,
                    modifier = Modifier.size(20.dp),
                )
                Text(
                    text = "My Payment QRs",
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 15.5.sp,
                    color = hk.inkPrimary,
                )
            }

            if (loading) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 36.dp),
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
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier.fillMaxWidth(),
                        border = BorderStroke(1.5.dp, spec.outline(hk)),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                PaymentMethodLogo(
                                    method = spec.id,
                                    bankName = activeBankName,
                                    size = 34.dp,
                                )
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Text(
                                            text = spec.label,
                                            fontWeight = FontWeight.ExtraBold,
                                            fontSize = 15.sp,
                                            color = hk.inkPrimary,
                                        )
                                        if (qrDto != null) {
                                            Surface(
                                                color = hk.settledSoft,
                                                shape = RoundedCornerShape(999.dp),
                                            ) {
                                                Text(
                                                    text = "Saved",
                                                    fontSize = 10.5.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = hk.settledText,
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                                )
                                            }
                                        }
                                    }
                                    Text(
                                        text = when {
                                            isBank && !activeBankName.isNullOrBlank() -> activeBankName
                                            qrDto != null -> "Tap preview to zoom or replace anytime"
                                            else -> spec.subtitle
                                        },
                                        fontSize = 12.sp,
                                        color = hk.inkSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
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
                                            .size(64.dp)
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
                                                    modifier = Modifier.size(20.dp),
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            // Nepal Bank Dropdown Selector inside Bank Transfer QR Card
                            if (isBank) {
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    HorizontalDivider(color = hk.border.copy(alpha = 0.5f))
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        ) {
                                            Icon(
                                                Icons.Rounded.AccountBalance,
                                                contentDescription = null,
                                                tint = spec.outline(hk),
                                                modifier = Modifier.size(15.dp),
                                            )
                                            Text(
                                                text = "Bank Name",
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = hk.inkPrimary,
                                            )
                                        }
                                        if (savingBankName) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                                            ) {
                                                CircularProgressIndicator(
                                                    color = spec.outline(hk),
                                                    strokeWidth = 2.dp,
                                                    modifier = Modifier.size(12.dp),
                                                )
                                                Text(
                                                    text = "Saving...",
                                                    fontSize = 11.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = spec.outline(hk),
                                                )
                                            }
                                        }
                                    }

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
                                            text = activeBankName ?: "Select your bank (Nepal)",
                                            fontSize = 13.sp,
                                            fontWeight = if (!activeBankName.isNullOrBlank()) FontWeight.Bold else FontWeight.Medium,
                                            color = if (!activeBankName.isNullOrBlank()) hk.inkPrimary else hk.inkMuted,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f),
                                        )
                                        Icon(
                                            imageVector = Icons.Rounded.KeyboardArrowDown,
                                            contentDescription = "Choose bank",
                                            tint = hk.inkSecondary,
                                            modifier = Modifier.size(20.dp),
                                        )
                                    }

                                    if (qrDto == null && !activeBankName.isNullOrBlank()) {
                                        Text(
                                            text = "$activeBankName will be saved when you upload your Bank QR.",
                                            fontSize = 11.sp,
                                            color = hk.inkMuted,
                                        )
                                    }
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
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
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 9.dp),
                                    modifier = Modifier.weight(1f),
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
                                            text = if (qrDto != null) "Replace QR" else "Upload ${spec.label} QR",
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
                                        modifier = Modifier.size(48.dp),
                                        shape = RoundedCornerShape(14.dp),
                                        border = BorderStroke(1.dp, hk.crimsonText.copy(alpha = 0.4f)),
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
                                                modifier = Modifier.size(20.dp),
                                            )
                                        } else {
                                            Icon(
                                                Icons.Rounded.DeleteOutline,
                                                contentDescription = "Remove ${spec.label} QR",
                                                modifier = Modifier.size(22.dp),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            Text(
                text = "Shown to friends when they settle up with you.",
                fontSize = 12.sp,
                color = hk.inkMuted,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 2.dp, bottom = 10.dp),
            )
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
            Surface(
                color = hk.card,
                shape = RoundedCornerShape(24.dp),
                modifier = Modifier
                    .fillMaxWidth(0.9f)
                    .widthIn(max = 380.dp)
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
