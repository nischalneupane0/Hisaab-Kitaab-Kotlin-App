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
import androidx.compose.foundation.shape.RoundedCornerShape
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
import com.hisaabkitaab.app.ui.components.OfflineModeBanner
import com.hisaabkitaab.app.ui.components.PaymentMethodLogo
import com.hisaabkitaab.app.ui.components.QrCropDialog
import com.hisaabkitaab.app.ui.components.ToastKind
import com.hisaabkitaab.app.ui.theme.HisaabColors
import com.hisaabkitaab.app.ui.theme.HisaabSizes
import com.hisaabkitaab.app.ui.theme.LocalHisaabColors
import com.hisaabkitaab.app.ui.theme.LocalIsOnline
import kotlinx.coroutines.launch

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

@Composable
fun MyPaymentQrsScreen(
    api: ApiClient,
    cacheStore: LocalCacheStore,
    user: UserDto,
    onBack: () -> Unit,
) {
    val hk = LocalHisaabColors.current
    val isOnline = LocalIsOnline.current
    val toast = LocalToastController.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val cachedQrs = remember { cacheStore.getMyPaymentQrs() }
    var qrsByMethod by remember {
        mutableStateOf((cachedQrs ?: emptyList()).associateBy { it.method.uppercase() })
    }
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
    var previewSpecAndModel by remember { mutableStateOf<Pair<QrPlatformSpec, Any>?>(null) }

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
                cacheStore.saveMyPaymentQrs(res.qrs)
                // Cache encrypted QR image bytes locally so they stay visible offline
                for (qr in res.qrs) {
                    val m = qr.method.uppercase()
                    val bytes = cacheStore.ensureQrImageCached(api, "my_$m", qr.updatedAt, qr.qrUrl)
                    if (bytes != null) {
                        qrBytesByMethod = qrBytesByMethod + (m to bytes)
                    }
                }
                // Remove stale cached images for platforms that no longer have a QR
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

    fun uploadCroppedQr(spec: QrPlatformSpec, compressed: CompressedCoverImage) {
        if (!requireOnline("upload your ${spec.label} QR")) return
        uploadingMethod = spec.id
        scope.launch {
            try {
                val res = api.uploadMyPaymentQr(spec.id, compressed.bytes, compressed.mimeType)
                val updatedMap = qrsByMethod + (spec.id to res.qr)
                qrsByMethod = updatedMap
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
                                text = "My Payment QRs",
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 18.sp,
                                color = hk.inkPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = "$uploadedCount of ${QR_PLATFORMS.size} platforms ready",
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
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Profile Hero Banner
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = Color.Transparent,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(
                        Brush.linearGradient(
                            listOf(Color(0xFF981926), Color(0xFF6B101A), Color(0xFF3A060D))
                        )
                    ),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    MemberAvatar(
                        name = user.name,
                        avatarUrl = user.avatarUrl,
                        size = 52.dp,
                        ringColor = Color(0xFFF6D277),
                    )
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = user.name,
                            color = Color.White,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 16.sp,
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
                    }
                }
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
                                PaymentMethodLogo(method = spec.id, size = 34.dp)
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
                                        text = if (qrDto != null) "Tap preview to zoom or replace anytime" else spec.subtitle,
                                        fontSize = 12.sp,
                                        color = hk.inkSecondary,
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
                                            .clickable { previewSpecAndModel = spec to qrImageModel }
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
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 2.dp, bottom = 10.dp),
            )
        }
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
        val (spec, model) = preview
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
                        PaymentMethodLogo(method = spec.id, size = 24.dp)
                        Text(
                            text = "${spec.label} QR",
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
