package com.hisaabkitaab.app.ui.dashboard

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.outlined.PushPin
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.foundation.BorderStroke
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.hisaabkitaab.app.BuildConfig
import com.hisaabkitaab.app.R
import com.hisaabkitaab.app.core.date.CalendarSystem
import com.hisaabkitaab.app.core.date.NepaliDateConverter
import com.hisaabkitaab.app.core.math.CurrencyFormatter
import com.hisaabkitaab.app.core.share.AppShare
import com.hisaabkitaab.app.core.update.AppUpdateChecker
import com.hisaabkitaab.app.core.update.AppUpdateInfo
import com.hisaabkitaab.app.core.update.UpdateCheckResult
import com.hisaabkitaab.app.data.local.LocalCacheStore
import com.hisaabkitaab.app.data.model.GroupSummaryDto
import com.hisaabkitaab.app.data.model.NotificationDto
import com.hisaabkitaab.app.data.model.UserDto
import com.hisaabkitaab.app.data.remote.ApiClient
import com.hisaabkitaab.app.push.HisaabPushManager
import com.hisaabkitaab.app.ui.auth.SignInMotion
import com.hisaabkitaab.app.ui.components.AutoConfirmSwitch
import com.hisaabkitaab.app.ui.components.AnimatedCalendarSwitch
import com.hisaabkitaab.app.ui.components.AnimatedThemeIcon
import com.hisaabkitaab.app.ui.components.AnimatedThemeSwitch
import com.hisaabkitaab.app.core.media.CompressedCoverImage
import com.hisaabkitaab.app.core.media.CoverImageCompressor
import com.hisaabkitaab.app.ui.components.CoverCropDialog
import com.hisaabkitaab.app.ui.components.DashboardGroupCardSkeleton
import com.hisaabkitaab.app.ui.components.LoadMoreShimmerCard
import com.hisaabkitaab.app.ui.components.LocalToastController
import com.hisaabkitaab.app.ui.components.MemberAvatar
import com.hisaabkitaab.app.ui.components.OfflineModeBanner
import com.hisaabkitaab.app.ui.components.ToastKind
import com.hisaabkitaab.app.ui.components.rememberShimmerBrush
import kotlinx.coroutines.delay
import com.hisaabkitaab.app.ui.theme.HisaabSizes
import com.hisaabkitaab.app.ui.theme.JetBrainsMonoFamily
import com.hisaabkitaab.app.ui.theme.LocalHisaabColors
import com.hisaabkitaab.app.ui.theme.LocalIsOnline
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DashboardScreen(
    api: ApiClient,
    cacheStore: LocalCacheStore,
    user: UserDto,
    isDark: Boolean,
    notifications: List<NotificationDto>,
    unreadCount: Int,
    onToggleTheme: () -> Unit,
    calendarSystem: CalendarSystem,
    onSelectCalendar: (CalendarSystem) -> Unit,
    onRefreshNotifications: () -> Unit,
    onMarkNotificationRead: (String) -> Unit,
    onMarkAllNotificationsRead: () -> Unit,
    onOpenGroup: (groupId: String, receiptId: String?, tab: String?, expenseId: String?) -> Unit,
    onCreateGroup: () -> Unit,
    onOpenQrScanner: () -> Unit,
    onOpenMyPaymentQrs: () -> Unit,
    onJoinCode: (String) -> Unit,
    onLogout: () -> Unit,
) {
    val hk = LocalHisaabColors.current
    val isOnline = LocalIsOnline.current
    val toast = LocalToastController.current
    val scope = rememberCoroutineScope()
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)

    fun requireOnline(action: String): Boolean {
        if (isOnline) return true
        toast.show(
            title = "Offline mode",
            body = "Connect to the internet to $action.",
            kind = ToastKind.INFO,
        )
        return false
    }

    val cachedGroups = remember { cacheStore.getGroups() }
    var groups by remember { mutableStateOf(LocalCacheStore.sortGroupsWithPins(cachedGroups ?: emptyList())) }
    var loading by remember { mutableStateOf(cachedGroups == null) }
    var refreshing by remember { mutableStateOf(false) }
    var pinningGroupId by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var joinCodeInput by remember { mutableStateOf("") }

    var notifSheetOpen by remember { mutableStateOf(false) }
    var signOutConfirmOpen by remember { mutableStateOf(false) }

    val context = LocalContext.current
    var checkingUpdate by remember { mutableStateOf(false) }
    var sharingApp by remember { mutableStateOf(false) }
    var availableUpdate by remember { mutableStateOf<AppUpdateInfo?>(null) }
    var updateDialogInfo by remember { mutableStateOf<AppUpdateInfo?>(null) }
    var didAutoCheckUpdate by remember { mutableStateOf(false) }

    // In-app update download & install state
    var updateDownloading by remember { mutableStateOf(false) }
    var updateDownloadedBytes by remember { mutableLongStateOf(0L) }
    var updateTotalBytes by remember { mutableLongStateOf(-1L) }
    var downloadedApkFile by remember { mutableStateOf<File?>(null) }
    var updateDownloadError by remember { mutableStateOf<String?>(null) }
    var updateDownloadJob by remember { mutableStateOf<Job?>(null) }

    fun launchApkInstaller(apkFile: File) {
        runCatching {
            val installIntent = AppUpdateChecker.createInstallApkIntent(context, apkFile)
            context.startActivity(installIntent)
        }.onFailure {
            toast.show(
                title = "Could not start installer",
                body = "Please allow installing unknown apps for Hisaab Kitaab and tap Install again.",
                kind = ToastKind.ERROR,
            )
        }
    }

    val unknownSourcesLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) {
        val readyFile = downloadedApkFile
        if (readyFile != null && readyFile.exists() && AppUpdateChecker.canInstallPackages(context)) {
            launchApkInstaller(readyFile)
        }
    }

    fun requestInstallApk(apkFile: File) {
        if (!apkFile.exists()) {
            updateDownloadError = "Downloaded file is missing. Tap Retry to download again."
            downloadedApkFile = null
            return
        }
        if (AppUpdateChecker.canInstallPackages(context)) {
            launchApkInstaller(apkFile)
        } else {
            toast.show(
                title = "Allow app installs",
                body = "Enable 'Allow from this source' for Hisaab Kitaab to complete the update.",
                kind = ToastKind.INFO,
            )
            runCatching {
                unknownSourcesLauncher.launch(AppUpdateChecker.createUnknownSourcesSettingsIntent(context))
            }.onFailure {
                launchApkInstaller(apkFile)
            }
        }
    }

    fun cancelUpdateDialog() {
        updateDownloadJob?.cancel()
        updateDownloadJob = null
        updateDownloading = false
        updateDownloadError = null
        updateDialogInfo = null
    }

    fun startInAppUpdateDownload(info: AppUpdateInfo) {
        if (!isOnline) {
            toast.show(
                title = "No internet connection",
                body = "Connect to the internet to download the update.",
                kind = ToastKind.ERROR,
            )
            return
        }
        if (info.apkDownloadUrl.isNullOrBlank()) {
            updateDownloadError = "No APK installer found on this GitHub release."
            return
        }
        updateDownloadJob?.cancel()
        updateDownloading = true
        updateDownloadError = null
        downloadedApkFile = null
        updateDownloadedBytes = 0L
        updateTotalBytes = info.apkSizeBytes ?: -1L

        updateDownloadJob = scope.launch {
            try {
                val apkFile = AppUpdateChecker.downloadUpdateApk(
                    context = context,
                    httpClient = api.httpClient,
                    info = info,
                    onProgress = { downloaded, total ->
                        updateDownloadedBytes = downloaded
                        updateTotalBytes = total
                    },
                )
                downloadedApkFile = apkFile
                updateDownloading = false
            } catch (_: CancellationException) {
                updateDownloading = false
            } catch (e: IOException) {
                updateDownloading = false
                updateDownloadError = "Download interrupted. Check your internet connection and try again."
            } catch (e: Exception) {
                updateDownloading = false
                updateDownloadError = e.message?.takeIf { it.isNotBlank() } ?: "Update download failed."
            } finally {
                updateDownloadJob = null
            }
        }
    }

    fun triggerUpdateCheck() {
        if (!isOnline) {
            toast.show(
                title = "No internet connection",
                body = "Connect to the internet to check for updates.",
                kind = ToastKind.ERROR,
            )
            return
        }
        if (checkingUpdate) return
        checkingUpdate = true
        scope.launch {
            try {
                when (val res = AppUpdateChecker.checkForUpdates(api.httpClient)) {
                    is UpdateCheckResult.Success -> {
                        val info = res.info
                        if (info.isUpdateAvailable) {
                            availableUpdate = info
                            drawerState.close()
                            updateDownloadError = null
                            downloadedApkFile = null
                            updateDialogInfo = info
                        } else {
                            availableUpdate = null
                            toast.show(
                                title = "You're up to date",
                                body = "Hisaab Kitaab v${info.currentVersion} is the latest release.",
                                kind = ToastKind.SUCCESS,
                            )
                        }
                    }
                    is UpdateCheckResult.Error -> {
                        toast.show(
                            title = if (res.isOffline) "No internet connection" else "Update check failed",
                            body = res.message,
                            kind = ToastKind.ERROR,
                        )
                    }
                }
            } finally {
                checkingUpdate = false
            }
        }
    }

    // Quietly check GitHub Releases once per session when online so a "New" badge appears if an update is out
    LaunchedEffect(isOnline) {
        if (isOnline && !didAutoCheckUpdate) {
            delay(1500L)
            val res = AppUpdateChecker.checkForUpdates(api.httpClient)
            if (res is UpdateCheckResult.Success) {
                didAutoCheckUpdate = true
                if (res.info.isUpdateAvailable) {
                    availableUpdate = res.info
                }
            }
        }
    }

    fun shareLatestApp() {
        if (sharingApp) return
        sharingApp = true
        scope.launch {
            try {
                val chooser = withContext(Dispatchers.IO) { AppShare.chooser(context) }
                context.startActivity(chooser)
                drawerState.close()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                toast.show("Unable to share right now", "Please try again.", ToastKind.ERROR)
            } finally {
                sharingApp = false
            }
        }
    }

    fun loadGroups(isPullRefresh: Boolean = false) {
        if (!isOnline) {
            loading = false
            refreshing = false
            if (isPullRefresh) {
                toast.show("Offline mode", "Showing saved data. Reconnect to refresh.", ToastKind.INFO)
            }
            return
        }
        scope.launch {
            if (isPullRefresh) refreshing = true
            try {
                val res = api.listGroups()
                val sorted = LocalCacheStore.sortGroupsWithPins(res.groups)
                groups = sorted
                cacheStore.saveGroups(sorted)
                // Quietly prefetch active groups & user's own payment QRs so they open cleanly offline
                cacheStore.prefetchGroupBundles(api, sorted.map { it.id })
                cacheStore.prefetchMyPaymentQrs(api)
                error = null
            } catch (e: Exception) {
                if (groups.isEmpty()) {
                    error = e.message ?: "Failed to load groups"
                }
            } finally {
                loading = false
                refreshing = false
            }
        }
    }

    fun toggleGroupPin(group: GroupSummaryDto) {
        if (!requireOnline("pin or unpin groups")) return
        if (pinningGroupId == group.id) return

        val nextPinned = !group.isPinned
        val optimisticPinnedAt = if (nextPinned) java.time.Instant.now().toString() else null
        val previousGroups = groups

        pinningGroupId = group.id
        groups = LocalCacheStore.sortGroupsWithPins(
            groups.map { item ->
                if (item.id == group.id) {
                    item.copy(isPinned = nextPinned, pinnedAt = optimisticPinnedAt)
                } else {
                    item
                }
            }
        )

        scope.launch {
            try {
                val res = api.pinGroup(group.id, nextPinned)
                groups = LocalCacheStore.sortGroupsWithPins(
                    groups.map { item ->
                        if (item.id == group.id) {
                            item.copy(isPinned = res.isPinned, pinnedAt = res.pinnedAt)
                        } else {
                            item
                        }
                    }
                )
                cacheStore.patchGroupPin(group.id, res.isPinned, res.pinnedAt)
                toast.show(
                    title = if (res.isPinned) "Group pinned" else "Group unpinned",
                    body = if (res.isPinned) {
                        "\"${group.name}\" will stay at the top of your list."
                    } else {
                        "\"${group.name}\" moved back to regular order."
                    },
                    kind = ToastKind.SUCCESS,
                )
            } catch (e: Exception) {
                groups = previousGroups
                toast.show(
                    title = "Could not update pin",
                    body = e.message ?: "Please try again.",
                    kind = ToastKind.ERROR,
                )
            } finally {
                pinningGroupId = null
            }
        }
    }

    LaunchedEffect(isOnline) {
        // loadGroups also clears pending indicators immediately when the connection drops.
        loadGroups()
    }

    val primaryCurrency = remember(groups) { groups.firstOrNull()?.currencyCode ?: "NPR" }
    val totalOwed = remember(groups, primaryCurrency) {
        groups.filter { it.currencyCode == primaryCurrency && it.myNetBalance > 0 }
            .sumOf { it.myNetBalance }
    }
    val totalOwe = remember(groups, primaryCurrency) {
        groups.filter { it.currencyCode == primaryCurrency && it.myNetBalance < 0 }
            .sumOf { -it.myNetBalance }
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            ModalDrawerSheet(
                drawerContainerColor = hk.card,
                drawerContentColor = hk.inkPrimary,
                modifier = Modifier.width(304.dp),
            ) {
                // Profile header (tap to open Profile section)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.linearGradient(
                                listOf(Color(0xFF981926), Color(0xFF6D101A), Color(0xFF3D070E))
                            )
                        )
                        .clickable {
                            scope.launch { drawerState.close() }
                            onOpenMyPaymentQrs()
                        }
                        .statusBarsPadding()
                        .padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        MemberAvatar(
                            name = user.name,
                            avatarUrl = user.avatarUrl,
                            size = HisaabSizes.avatarLarge,
                            ringColor = Color(0xFFF6D277),
                            photoFadeMs = SignInMotion.ExitMs,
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
                            val phone = user.phoneNumber?.takeIf { it.isNotBlank() }
                            if (phone != null) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Phone,
                                        contentDescription = null,
                                        tint = Color(0xFFF6D277),
                                        modifier = Modifier.size(12.dp),
                                    )
                                    Text(
                                        text = phone,
                                        color = Color(0xFFF6D277),
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                }

                OfflineModeBanner(isOnline = isOnline)
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 12.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    NavigationDrawerItem(
                        icon = { Icon(Icons.Rounded.Group, contentDescription = null, modifier = Modifier.size(HisaabSizes.iconNav)) },
                        label = { Text("My Groups", fontSize = 14.sp, fontWeight = FontWeight.Bold) },
                        badge = {
                            if (groups.isNotEmpty()) {
                                Text("${groups.size}", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                            }
                        },
                        selected = true,
                        onClick = { scope.launch { drawerState.close() } },
                        colors = NavigationDrawerItemDefaults.colors(
                            selectedContainerColor = hk.crimsonSoft,
                            selectedIconColor = hk.crimsonText,
                            selectedTextColor = hk.crimsonText,
                            selectedBadgeColor = hk.crimsonText,
                        ),
                    )
                    NavigationDrawerItem(
                        icon = { Icon(Icons.Rounded.Person, contentDescription = null, modifier = Modifier.size(HisaabSizes.iconNav)) },
                        label = {
                            Column {
                                Text("Profile", fontSize = 14.sp, fontWeight = FontWeight.Bold)
                                Text(
                                    text = "Photo, phone & Payment QRs",
                                    fontSize = 11.sp,
                                    color = hk.inkMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        },
                        selected = false,
                        onClick = {
                            scope.launch { drawerState.close() }
                            onOpenMyPaymentQrs()
                        },
                        colors = NavigationDrawerItemDefaults.colors(
                            unselectedIconColor = hk.crimsonText,
                            unselectedTextColor = hk.inkPrimary,
                        ),
                    )
                    NavigationDrawerItem(
                        icon = { Icon(Icons.Rounded.QrCodeScanner, contentDescription = null, modifier = Modifier.size(HisaabSizes.iconNav)) },
                        label = { Text("Scan Invite QR", fontSize = 14.sp, fontWeight = FontWeight.SemiBold) },
                        selected = false,
                        onClick = {
                            scope.launch { drawerState.close() }
                            if (requireOnline("scan a group QR code")) {
                                onOpenQrScanner()
                            }
                        },
                        colors = NavigationDrawerItemDefaults.colors(
                            unselectedIconColor = hk.inkSecondary,
                            unselectedTextColor = hk.inkPrimary,
                        ),
                    )

                    Spacer(Modifier.height(8.dp))
                    HorizontalDivider(color = hk.border.copy(alpha = 0.6f))
                    Spacer(Modifier.height(8.dp))

                    // Animated Light/Dark Appearance Toggle Row
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .clickable { onToggleTheme() }
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            AnimatedThemeIcon(
                                isDark = isDark,
                                size = HisaabSizes.iconNav,
                                sunColor = Color(0xFFD97706),
                                moonColor = Color(0xFFF6D277),
                            )
                            Text(
                                text = if (isDark) "Dark Mode" else "Light Mode",
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 14.sp,
                                color = hk.inkPrimary,
                            )
                        }
                        AnimatedThemeSwitch(
                            isDark = isDark,
                            onToggle = onToggleTheme,
                        )
                    }

                    // The icon tracks the thumb during both taps and drags.
                    val calendarThumb = remember {
                        Animatable(if (calendarSystem == CalendarSystem.BS) 1f else 0f)
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .clickable {
                                onSelectCalendar(
                                    if (calendarSystem == CalendarSystem.BS) CalendarSystem.AD else CalendarSystem.BS
                                )
                            }
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.CalendarMonth,
                                contentDescription = null,
                                tint = lerp(hk.crimsonText, hk.settledText, calendarThumb.value.coerceIn(0f, 1f)),
                                modifier = Modifier.size(HisaabSizes.iconNav),
                            )
                            Text("Date Calendar", fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = hk.inkPrimary)
                        }
                        AnimatedCalendarSwitch(
                            calendarSystem = calendarSystem,
                            onSelect = onSelectCalendar,
                            thumbAnim = calendarThumb,
                        )
                    }

                    Spacer(Modifier.height(10.dp))
                    HorizontalDivider(color = hk.border.copy(alpha = 0.6f))
                    Spacer(Modifier.height(10.dp))

                    // Share App Option (always shares the latest GitHub release)
                    NavigationDrawerItem(
                        icon = {
                            if (sharingApp) {
                                CircularProgressIndicator(
                                    color = hk.crimsonText,
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.size(20.dp),
                                )
                            } else {
                                Icon(
                                    Icons.Rounded.Share,
                                    contentDescription = null,
                                    modifier = Modifier.size(HisaabSizes.iconNav),
                                )
                            }
                        },
                        label = {
                            Text(
                                text = "Share App",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                        },
                        selected = false,
                        onClick = { shareLatestApp() },
                        colors = NavigationDrawerItemDefaults.colors(
                            unselectedIconColor = hk.crimsonText,
                            unselectedTextColor = hk.inkPrimary,
                        ),
                    )

                    // Check for Updates Option directly below Share App
                    NavigationDrawerItem(
                        icon = {
                            if (checkingUpdate) {
                                Box(Modifier.size(HisaabSizes.iconNav), contentAlignment = Alignment.Center) {
                                    CircularProgressIndicator(
                                        color = hk.settledText,
                                        strokeWidth = 2.dp,
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                            } else {
                                Icon(
                                    Icons.Rounded.SystemUpdate,
                                    contentDescription = null,
                                    modifier = Modifier.size(HisaabSizes.iconNav),
                                )
                            }
                        },
                        label = {
                            Column {
                                Text(
                                    text = "Check for Updates",
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = when {
                                        checkingUpdate -> "Checking…"
                                        availableUpdate != null -> "v${availableUpdate!!.latestVersion} available"
                                        else -> "Current v${BuildConfig.VERSION_NAME}"
                                    },
                                    fontSize = 11.sp,
                                    color = if (availableUpdate != null) hk.settledText else hk.inkMuted,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        },
                        badge = {
                            if (availableUpdate != null) {
                                Surface(
                                    color = hk.settledSoft,
                                    shape = RoundedCornerShape(999.dp),
                                    modifier = Modifier.border(
                                        1.dp,
                                        hk.settled.copy(alpha = 0.5f),
                                        RoundedCornerShape(999.dp),
                                    ),
                                ) {
                                    Text(
                                        text = "New",
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = hk.settledText,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                    )
                                }
                            }
                        },
                        selected = false,
                        onClick = { triggerUpdateCheck() },
                        colors = NavigationDrawerItemDefaults.colors(
                            unselectedIconColor = if (availableUpdate != null) hk.settledText else hk.inkSecondary,
                            unselectedTextColor = hk.inkPrimary,
                        ),
                    )
                }

                // Bottom Sign Out Section
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 12.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    HorizontalDivider(color = hk.border.copy(alpha = 0.6f))
                    NavigationDrawerItem(
                        icon = { Icon(Icons.AutoMirrored.Rounded.Logout, contentDescription = null, modifier = Modifier.size(HisaabSizes.iconNav)) },
                        label = { Text("Sign Out", fontSize = 14.sp, fontWeight = FontWeight.Bold) },
                        selected = false,
                        onClick = {
                            scope.launch { drawerState.close() }
                            signOutConfirmOpen = true
                        },
                        colors = NavigationDrawerItemDefaults.colors(
                            unselectedIconColor = hk.crimsonText,
                            unselectedTextColor = hk.crimsonText,
                        ),
                    )
                }
            }
        },
    ) {
    Scaffold(
        containerColor = hk.canvas,
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = {
                    if (requireOnline("create a new group")) {
                        onCreateGroup()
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
                text = { Text("New Group", fontSize = 14.sp, fontWeight = FontWeight.Bold) },
            )
        },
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
                        .padding(horizontal = 8.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        IconButton(
                            onClick = { scope.launch { drawerState.open() } },
                            modifier = Modifier.size(HisaabSizes.touchTarget),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Menu,
                                contentDescription = "Open menu",
                                tint = hk.inkPrimary,
                                modifier = Modifier.size(HisaabSizes.iconNav),
                            )
                        }
                        Surface(
                            color = Color.White,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.size(36.dp),
                        ) {
                            Icon(
                                painter = painterResource(id = R.drawable.ic_hisaab_logo),
                                contentDescription = "Hisaab Kitaab",
                                tint = Color.Unspecified,
                                modifier = Modifier.fillMaxSize().padding(2.dp),
                            )
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Hisaab ", fontWeight = FontWeight.ExtraBold, fontSize = 18.sp, color = hk.brandHisaab)
                            Text("Kitaab", fontWeight = FontWeight.ExtraBold, fontSize = 18.sp, color = hk.brandKitaab)
                        }
                    }

                    // Clean uncluttered top-right: Notifications Bell with cutout-ring badge
                    IconButton(
                        onClick = {
                            notifSheetOpen = true
                            onRefreshNotifications()
                        },
                        modifier = Modifier
                            .padding(end = 4.dp)
                            .size(HisaabSizes.touchTarget),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                Icons.Rounded.Notifications,
                                contentDescription = "Notifications",
                                tint = hk.inkPrimary,
                                modifier = Modifier.size(HisaabSizes.iconNav),
                            )
                            if (unreadCount > 0) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .offset(x = 6.dp, y = (-5).dp)
                                        .defaultMinSize(minWidth = 18.dp, minHeight = 18.dp)
                                        .clip(CircleShape)
                                        .background(hk.cardAlt)
                                        .padding(1.5.dp)
                                        .clip(CircleShape)
                                        .background(hk.crimson)
                                        .padding(horizontal = 4.dp),
                                ) {
                                    Text(
                                        text = if (unreadCount > 9) "9+" else "$unreadCount",
                                        color = Color.White,
                                        fontSize = 10.sp,
                                        lineHeight = 10.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                    )
                                }
                            }
                        }
                    }
                }
            }
            OfflineModeBanner(isOnline = isOnline)
            }
        },
    ) { padding ->
        val swipeOpenThresholdPx = with(LocalDensity.current) { 52.dp.toPx() }
        PullToRefreshBox(
            isRefreshing = refreshing,
            onRefresh = {
                loadGroups(isPullRefresh = true)
                onRefreshNotifications()
            },
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .pointerInput(drawerState) {
                    var cumulativeRight = 0f
                    var openedInGesture = false
                    detectHorizontalDragGestures(
                        onDragStart = {
                            cumulativeRight = 0f
                            openedInGesture = false
                        },
                        onDragEnd = {
                            cumulativeRight = 0f
                            openedInGesture = false
                        },
                        onDragCancel = {
                            cumulativeRight = 0f
                            openedInGesture = false
                        },
                        onHorizontalDrag = { _, dragAmount ->
                            if (!openedInGesture && drawerState.isClosed) {
                                if (dragAmount > 0f) {
                                    cumulativeRight += dragAmount
                                    if (cumulativeRight >= swipeOpenThresholdPx) {
                                        openedInGesture = true
                                        scope.launch { drawerState.open() }
                                    }
                                } else {
                                    cumulativeRight = (cumulativeRight + dragAmount).coerceAtLeast(0f)
                                }
                            }
                        },
                    )
                },
        ) {
        val listState = rememberLazyListState()
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 92.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // High-Contrast Crimson Snapshot Hero Banner
            item(key = "hero_snapshot", contentType = "hero") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(24.dp))
                        .background(
                            Brush.linearGradient(
                                listOf(Color(0xFF981926), Color(0xFF6D101A), Color(0xFF3D070E))
                            )
                        )
                        .border(1.dp, Color(0xFFF6D277).copy(alpha = 0.4f), RoundedCornerShape(24.dp))
                        .padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Text(
                        text = "OVERALL SNAPSHOT ($primaryCurrency)",
                        color = Color(0xFFF6D277),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.sp,
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            horizontalAlignment = Alignment.Start,
                        ) {
                            Text("You are owed", color = Color.White.copy(alpha = 0.9f), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            Spacer(Modifier.height(3.dp))
                            StyledAmountText(
                                minor = totalOwed,
                                currencyCode = primaryCurrency,
                                color = Color(0xFF6EE7B7),
                                wholeSizeSp = 24f,
                            )
                        }
                        Box(
                            modifier = Modifier
                                .padding(horizontal = 12.dp)
                                .width(1.dp)
                                .height(42.dp)
                                .background(Color.White.copy(alpha = 0.22f)),
                        )
                        Column(
                            modifier = Modifier.weight(1f),
                            horizontalAlignment = Alignment.End,
                        ) {
                            Text("You owe", color = Color.White.copy(alpha = 0.9f), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            Spacer(Modifier.height(3.dp))
                            StyledAmountText(
                                minor = totalOwe,
                                currencyCode = primaryCurrency,
                                color = if (totalOwe > 0L) Color(0xFFFDA4AF) else Color.White,
                                wholeSizeSp = 24f,
                            )
                        }
                    }

                    HorizontalDivider(color = Color.White.copy(alpha = 0.2f))

                    // Quick Join by Invite Code or QR Scan (single clean row — New Group lives in the FAB!)
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        OutlinedTextField(
                            value = joinCodeInput,
                            onValueChange = { joinCodeInput = it },
                            placeholder = { Text("Invite code e.g. K7M9P2", fontSize = 13.sp, maxLines = 1) },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedContainerColor = hk.card,
                                unfocusedContainerColor = hk.card,
                                focusedTextColor = hk.inkPrimary,
                                unfocusedTextColor = hk.inkPrimary,
                                focusedPlaceholderColor = hk.inkMuted,
                                unfocusedPlaceholderColor = hk.inkMuted,
                                cursorColor = hk.brass,
                                focusedBorderColor = Color(0xFFF6D277),
                                unfocusedBorderColor = Color(0xFFF6D277).copy(alpha = 0.65f),
                            ),
                            modifier = Modifier.weight(1f),
                        )
                        Surface(
                            onClick = onOpenQrScanner,
                            color = Color(0xFFFFF8EC),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.size(52.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    Icons.Rounded.QrCodeScanner,
                                    contentDescription = "Scan QR",
                                    tint = Color(0xFFB3202E),
                                    modifier = Modifier.size(HisaabSizes.iconNav),
                                )
                            }
                        }
                        Button(
                            onClick = {
                                val cleaned = joinCodeInput.trim().replace(Regex("^.*/join/", RegexOption.IGNORE_CASE), "").uppercase()
                                if (cleaned.isNotEmpty()) {
                                    if (requireOnline("join a group")) {
                                        joinCodeInput = ""
                                        onJoinCode(cleaned)
                                    }
                                }
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color(0xFFE8B546),
                                contentColor = Color(0xFF210C05),
                            ),
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            modifier = Modifier.height(52.dp),
                        ) {
                            Text("Join", fontWeight = FontWeight.ExtraBold, fontSize = 14.sp)
                        }
                    }
                }
            }

            // Section Header
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Your Groups", fontWeight = FontWeight.ExtraBold, fontSize = 18.sp, color = hk.inkPrimary)
                    Text(
                        text = if (loading) "Loading..." else "${groups.size} active",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = hk.inkMuted,
                    )
                }
            }

            if (isOnline && error != null) {
                item {
                    Surface(
                        color = hk.crimsonSoft,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(error!!, color = hk.crimsonText, fontSize = 13.sp, modifier = Modifier.padding(14.dp))
                    }
                }
            }

            if (!isOnline && groups.isEmpty()) {
                item {
                    Text("No groups saved offline. Reconnect to load your groups.", color = hk.inkSecondary)
                }
            } else if (loading && groups.isEmpty()) {
                item(key = "groups_skeleton", contentType = "skeleton") {
                    val shimmerBrush = rememberShimmerBrush()
                    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        repeat(3) {
                            DashboardGroupCardSkeleton(brush = shimmerBrush)
                        }
                    }
                }
            } else if (!loading && groups.isEmpty()) {
                item {
                    Surface(
                        color = hk.card,
                        shape = RoundedCornerShape(20.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, hk.border, RoundedCornerShape(20.dp)),
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.padding(28.dp),
                        ) {
                            Text("No friend groups yet", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = hk.inkPrimary)
                            Spacer(Modifier.height(6.dp))
                            Text(
                                "Create a group for your next trip, dinner, or flatmates, or enter an invite code above.",
                                fontSize = 13.sp,
                                color = hk.inkSecondary,
                            )
                            Spacer(Modifier.height(14.dp))
                            Button(
                                onClick = {
                                    if (requireOnline("create a new group")) {
                                        onCreateGroup()
                                    }
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = hk.crimson, contentColor = Color.White),
                                shape = RoundedCornerShape(12.dp),
                            ) {
                                Text("Create Your First Group", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }

            items(groups, key = { it.id }, contentType = { "group_card" }) { g ->
                GroupCard(
                    group = g,
                    coverUrl = api.resolveAssetUrl(g.coverUrl),
                    isPinning = pinningGroupId == g.id,
                    onTogglePin = { toggleGroupPin(g) },
                    onClick = { onOpenGroup(g.id, null, null, null) },
                    modifier = Modifier.animateItem(),
                )
            }
        }
        }
    }
    }

    if (notifSheetOpen) {
        ModalBottomSheet(
            onDismissRequest = { notifSheetOpen = false },
            containerColor = hk.card,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .navigationBarsPadding(),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Notifications", fontWeight = FontWeight.ExtraBold, fontSize = 18.sp, color = hk.inkPrimary)
                    if (unreadCount > 0) {
                        TextButton(onClick = onMarkAllNotificationsRead) {
                            Text("Mark all read", color = hk.settledText, fontWeight = FontWeight.Bold)
                        }
                    }
                }

                if (notifications.isEmpty()) {
                    Text(
                        "No notifications yet. You're all caught up!",
                        color = hk.inkMuted,
                        fontSize = 13.sp,
                        modifier = Modifier.padding(vertical = 28.dp),
                    )
                } else {
                    var visibleNotifCount by remember(notifSheetOpen) { mutableIntStateOf(15) }
                    val notifListState = rememberLazyListState()
                    val visibleNotifications = remember(notifications, visibleNotifCount) {
                        notifications.take(visibleNotifCount)
                    }
                    val hasMoreNotifs = notifications.size > visibleNotifCount
                    val nearNotifEnd by remember(notifListState, hasMoreNotifs) {
                        derivedStateOf {
                            if (!hasMoreNotifs) return@derivedStateOf false
                            val info = notifListState.layoutInfo
                            val last = info.visibleItemsInfo.lastOrNull()?.index ?: 0
                            info.totalItemsCount > 0 && last >= info.totalItemsCount - 3
                        }
                    }
                    LaunchedEffect(nearNotifEnd, visibleNotifCount) {
                        if (nearNotifEnd && hasMoreNotifs) {
                            delay(120L)
                            visibleNotifCount += 15
                        }
                    }

                    LazyColumn(
                        state = notifListState,
                        modifier = Modifier.heightIn(max = 420.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(bottom = 20.dp),
                    ) {
                        items(visibleNotifications, key = { it.id }, contentType = { "notification_card" }) { n ->
                            val actorName = remember(n.id, n.actorName, n.payload) {
                                n.actorName?.takeIf { it.isNotBlank() }
                                    ?: n.payload["actorName"]?.toString()?.trim('"')?.takeIf { it.isNotBlank() }
                            }
                            val actorAvatar = remember(n.id, n.actorAvatarUrl, n.payload) {
                                n.actorAvatarUrl?.takeIf { it.isNotBlank() }
                                    ?: n.payload["actorAvatarUrl"]?.toString()?.trim('"')?.takeIf { it.isNotBlank() }
                            }
                            val notifTime = remember(n.createdAt, calendarSystem) {
                                NepaliDateConverter.formatDateTime(n.createdAt, calendarSystem)
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(if (n.isRead) hk.card else hk.brassSoft)
                                    .border(1.dp, hk.border.copy(alpha = 0.6f), RoundedCornerShape(14.dp))
                                    .clickable {
                                        if (!n.isRead) onMarkNotificationRead(n.id)
                                        notifSheetOpen = false
                                        val gId = n.groupId
                                        if (!gId.isNullOrBlank()) {
                                            val receiptId = if (n.type == "SETTLEMENT_CONFIRMED" || n.type == "SETTLEMENT_PENDING") {
                                                n.payload["settlementId"]?.toString()?.trim('"')
                                            } else null
                                            val expenseId = if (n.type == "EXPENSE_ADDED" || n.type == "EXPENSE_UPDATED") {
                                                n.payload["expenseId"]?.toString()?.trim('"')
                                            } else null
                                            val tab = HisaabPushManager.targetTabForType(n.type)
                                            onOpenGroup(gId, receiptId, tab, expenseId)
                                        }
                                    }
                                    .padding(12.dp),
                                verticalAlignment = Alignment.Top,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                MemberAvatar(
                                    name = actorName ?: n.title,
                                    avatarUrl = actorAvatar,
                                    size = 38.dp,
                                )
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(3.dp),
                                ) {
                                    Text(
                                        text = n.title,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.sp,
                                        color = hk.inkPrimary,
                                    )
                                    Text(
                                        text = buildAnnotatedString {
                                            val name = actorName
                                            val idx = if (!name.isNullOrBlank()) n.body.indexOf(name) else -1
                                            if (idx >= 0 && name != null) {
                                                append(n.body.substring(0, idx))
                                                withStyle(SpanStyle(fontWeight = FontWeight.ExtraBold, color = hk.inkPrimary)) {
                                                    append(name)
                                                }
                                                append(n.body.substring(idx + name.length))
                                            } else {
                                                append(n.body)
                                            }
                                        },
                                        fontSize = 12.sp,
                                        lineHeight = 17.sp,
                                        color = hk.inkSecondary,
                                    )
                                    Text(
                                        text = notifTime,
                                        fontSize = 11.sp,
                                        color = hk.inkMuted,
                                    )
                                }
                            }
                        }
                        if (hasMoreNotifs) {
                            item(key = "notifs_load_more", contentType = "load_more") {
                                LoadMoreShimmerCard(label = "Loading earlier notifications...")
                            }
                        }
                    }
                }
            }
        }
    }

    updateDialogInfo?.let { info ->
        val sizeText = remember(info.apkSizeBytes) { AppUpdateChecker.formatSizeMb(info.apkSizeBytes) }
        val readyFile = downloadedApkFile?.takeIf { it.exists() }
        val notePoints = remember(info.releaseNotes) {
            AppUpdateChecker.parseReleaseNotes(info.releaseNotes)
        }
        val progressFraction = if (updateTotalBytes > 0L) {
            (updateDownloadedBytes.toFloat() / updateTotalBytes.toFloat()).coerceIn(0f, 1f)
        } else null
        val progressPct = progressFraction?.let { (it * 100f).toInt() }
        val downloadedLabel = AppUpdateChecker.formatSizeMb(updateDownloadedBytes) ?: "0.0 MB"
        val totalLabel = AppUpdateChecker.formatSizeMb(updateTotalBytes.takeIf { it > 0L }) ?: sizeText

        Dialog(
            onDismissRequest = {
                if (!updateDownloading) cancelUpdateDialog()
            },
            properties = DialogProperties(usePlatformDefaultWidth = false),
        ) {
            Surface(
                color = hk.card,
                shape = RoundedCornerShape(24.dp),
                tonalElevation = 8.dp,
                modifier = Modifier
                    .fillMaxWidth(0.92f)
                    .widthIn(max = 390.dp)
                    .border(1.dp, hk.border, RoundedCornerShape(24.dp)),
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    // Clean Header Banner
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 18.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(50.dp)
                                .clip(CircleShape)
                                .background(if (updateDownloadError != null) hk.crimsonSoft else hk.settledSoft),
                        ) {
                            Icon(
                                imageVector = when {
                                    updateDownloadError != null -> Icons.Rounded.ErrorOutline
                                    readyFile != null -> Icons.Rounded.CheckCircle
                                    updateDownloading -> Icons.Rounded.Downloading
                                    else -> Icons.Rounded.SystemUpdate
                                },
                                contentDescription = null,
                                tint = if (updateDownloadError != null) hk.crimsonText else hk.settledText,
                                modifier = Modifier.size(26.dp),
                            )
                        }

                        Text(
                            text = when {
                                readyFile != null -> "Ready to Install"
                                updateDownloading -> "Downloading Update..."
                                else -> "Update Available"
                            },
                            fontSize = 19.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = hk.inkPrimary,
                        )

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Surface(
                                color = hk.settledSoft,
                                shape = RoundedCornerShape(999.dp),
                                modifier = Modifier.border(
                                    1.dp,
                                    hk.settled.copy(alpha = 0.5f),
                                    RoundedCornerShape(999.dp),
                                ),
                            ) {
                                Text(
                                    text = "v${info.currentVersion} → v${info.latestVersion}",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = hk.settledText,
                                    modifier = Modifier.padding(horizontal = 11.dp, vertical = 4.dp),
                                )
                            }
                            if (sizeText != null) {
                                Surface(
                                    color = hk.cardAlt,
                                    shape = RoundedCornerShape(999.dp),
                                    modifier = Modifier.border(1.dp, hk.border, RoundedCornerShape(999.dp)),
                                ) {
                                    Text(
                                        text = sizeText,
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = hk.inkSecondary,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                    )
                                }
                            }
                        }
                    }

                    // Body Content
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp)
                            .padding(bottom = 18.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        when {
                            updateDownloading -> {
                                val targetFrac = progressFraction ?: 0f
                                val animatedProgress by animateFloatAsState(
                                    targetValue = targetFrac,
                                    animationSpec = tween(durationMillis = 160, easing = FastOutSlowInEasing),
                                    label = "apk_download_progress",
                                )
                                val isConnecting = updateDownloadedBytes <= 0L
                                Surface(
                                    color = hk.cardAlt,
                                    shape = RoundedCornerShape(16.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .border(1.dp, hk.border.copy(alpha = 0.7f), RoundedCornerShape(16.dp)),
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
                                            Text(
                                                text = if (isConnecting) "Connecting to GitHub..." else "Downloading installer...",
                                                fontSize = 12.5.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = hk.inkPrimary,
                                            )
                                            if (!isConnecting && progressPct != null) {
                                                Text(
                                                    text = "$progressPct%",
                                                    fontFamily = JetBrainsMonoFamily,
                                                    fontSize = 13.sp,
                                                    color = hk.settledText,
                                                    fontWeight = FontWeight.ExtraBold,
                                                )
                                            }
                                        }

                                        if (isConnecting || progressFraction == null) {
                                            LinearProgressIndicator(
                                                color = hk.settled,
                                                trackColor = hk.border.copy(alpha = 0.45f),
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .height(9.dp)
                                                    .clip(RoundedCornerShape(999.dp)),
                                            )
                                        } else {
                                            // Custom smooth capsule bar (zero M3 stop dot or white gap)
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .height(10.dp)
                                                    .clip(RoundedCornerShape(999.dp))
                                                    .background(hk.border.copy(alpha = 0.42f)),
                                            ) {
                                                Box(
                                                    modifier = Modifier
                                                        .fillMaxWidth(animatedProgress.coerceIn(0.02f, 1f))
                                                        .fillMaxHeight()
                                                        .clip(RoundedCornerShape(999.dp))
                                                        .background(
                                                            Brush.horizontalGradient(
                                                                listOf(hk.settled, hk.settledText)
                                                            )
                                                        ),
                                                )
                                            }
                                        }

                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Text(
                                                text = if (totalLabel != null) "$downloadedLabel / $totalLabel" else downloadedLabel,
                                                fontFamily = JetBrainsMonoFamily,
                                                fontSize = 11.5.sp,
                                                color = hk.inkSecondary,
                                                fontWeight = FontWeight.SemiBold,
                                            )
                                            Text(
                                                text = "Keep app open",
                                                fontSize = 11.sp,
                                                color = hk.inkMuted,
                                            )
                                        }
                                    }
                                }
                            }

                            readyFile != null -> {
                                Surface(
                                    color = hk.settledSoft.copy(alpha = 0.65f),
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .border(1.dp, hk.settled.copy(alpha = 0.4f), RoundedCornerShape(14.dp)),
                                ) {
                                    Text(
                                        text = "Hisaab Kitaab v${info.latestVersion} is downloaded and ready. Tap Install below to update without losing any data or sign-in.",
                                        fontSize = 13.sp,
                                        lineHeight = 19.sp,
                                        color = hk.inkPrimary,
                                        modifier = Modifier.padding(14.dp),
                                    )
                                }
                            }

                            else -> {
                                if (updateDownloadError != null) {
                                    Surface(
                                        color = hk.crimsonSoft,
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .border(1.dp, hk.crimson.copy(alpha = 0.45f), RoundedCornerShape(12.dp)),
                                    ) {
                                        Text(
                                            text = updateDownloadError!!,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = hk.crimsonText,
                                            modifier = Modifier.padding(12.dp),
                                        )
                                    }
                                }

                                Text(
                                    text = "What's new",
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = hk.inkPrimary,
                                )

                                Surface(
                                    color = hk.cardAlt,
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(max = 220.dp)
                                        .border(1.dp, hk.border.copy(alpha = 0.7f), RoundedCornerShape(14.dp)),
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .verticalScroll(rememberScrollState())
                                            .padding(14.dp),
                                        verticalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        if (notePoints.isEmpty()) {
                                            Row(
                                                horizontalArrangement = Arrangement.spacedBy(9.dp),
                                                verticalAlignment = Alignment.Top,
                                            ) {
                                                Box(
                                                    modifier = Modifier
                                                        .padding(top = 6.dp)
                                                        .size(6.dp)
                                                        .clip(CircleShape)
                                                        .background(hk.settled),
                                                )
                                                Text(
                                                    text = "Bug fixes, smoother UI transitions, and performance improvements.",
                                                    fontSize = 12.5.sp,
                                                    lineHeight = 18.sp,
                                                    color = hk.inkSecondary,
                                                )
                                            }
                                        } else {
                                            notePoints.forEach { point ->
                                                Row(
                                                    horizontalArrangement = Arrangement.spacedBy(9.dp),
                                                    verticalAlignment = Alignment.Top,
                                                    modifier = Modifier.fillMaxWidth(),
                                                ) {
                                                    Box(
                                                        modifier = Modifier
                                                            .padding(top = 6.dp)
                                                            .size(6.dp)
                                                            .clip(CircleShape)
                                                            .background(hk.settled),
                                                    )
                                                    Text(
                                                        text = buildAnnotatedString {
                                                            if (!point.heading.isNullOrBlank()) {
                                                                withStyle(
                                                                    SpanStyle(
                                                                        fontWeight = FontWeight.Bold,
                                                                        color = hk.inkPrimary,
                                                                    )
                                                                ) {
                                                                    append(point.heading)
                                                                    append(": ")
                                                                }
                                                            }
                                                            append(point.detail)
                                                        },
                                                        fontSize = 12.5.sp,
                                                        lineHeight = 18.sp,
                                                        color = hk.inkSecondary,
                                                        modifier = Modifier.weight(1f),
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Clean Balanced Footer Bar
                    HorizontalDivider(color = hk.border.copy(alpha = 0.6f))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(hk.cardAlt)
                            .padding(start = 18.dp, end = 18.dp, top = 14.dp, bottom = 18.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        OutlinedButton(
                            onClick = { cancelUpdateDialog() },
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, hk.border),
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = hk.card,
                                contentColor = hk.inkSecondary,
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .height(44.dp),
                        ) {
                            Text(
                                text = "Cancel",
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.5.sp,
                            )
                        }

                        if (!updateDownloading) {
                            if (readyFile != null) {
                                Button(
                                    onClick = { requestInstallApk(readyFile) },
                                    shape = RoundedCornerShape(12.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = hk.settled,
                                        contentColor = Color.White,
                                    ),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(44.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.InstallMobile,
                                        contentDescription = null,
                                        modifier = Modifier.size(17.dp),
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text("Install", fontWeight = FontWeight.Bold, fontSize = 13.5.sp)
                                }
                            } else {
                                Button(
                                    onClick = { startInAppUpdateDownload(info) },
                                    shape = RoundedCornerShape(12.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = hk.settled,
                                        contentColor = Color.White,
                                    ),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(44.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Download,
                                        contentDescription = null,
                                        modifier = Modifier.size(17.dp),
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = if (updateDownloadError != null) "Retry" else "Update",
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.5.sp,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (signOutConfirmOpen) {
        AlertDialog(
            onDismissRequest = { signOutConfirmOpen = false },
            containerColor = hk.card,
            title = { Text("Sign out?", fontWeight = FontWeight.Bold, color = hk.inkPrimary) },
            text = {
                Text(
                    "Sign out of ${user.email} on this device? Your groups and balances stay saved and other devices remain signed in.",
                    color = hk.inkSecondary,
                    fontSize = 13.sp,
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        signOutConfirmOpen = false
                        onLogout()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = hk.crimson, contentColor = Color.White),
                ) {
                    Text("Sign Out", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { signOutConfirmOpen = false }) {
                    Text("Cancel", color = hk.inkSecondary)
                }
            },
        )
    }
}

@Composable
private fun StyledAmountText(
    minor: Long,
    currencyCode: String,
    color: Color,
    wholeSizeSp: Float,
) {
    val parts = remember(minor, currencyCode) {
        CurrencyFormatter.formatParts(minor, currencyCode)
    }
    Text(
        text = buildAnnotatedString {
            if (parts.sign.isNotEmpty()) {
                withStyle(SpanStyle(fontSize = wholeSizeSp.sp, fontWeight = FontWeight.ExtraBold, color = color)) {
                    append(parts.sign)
                }
            }
            withStyle(
                SpanStyle(
                    fontSize = (wholeSizeSp * 0.62f).sp,
                    fontWeight = FontWeight.Bold,
                    color = color.copy(alpha = 0.85f),
                )
            ) {
                append("${parts.symbol} ")
            }
            withStyle(
                SpanStyle(
                    fontSize = wholeSizeSp.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = color,
                    fontFeatureSettings = "tnum",
                )
            ) {
                append(parts.whole)
            }
            if (parts.fraction.isNotEmpty()) {
                withStyle(
                    SpanStyle(
                        fontSize = (wholeSizeSp * 0.68f).sp,
                        fontWeight = FontWeight.SemiBold,
                        color = color.copy(alpha = 0.82f),
                        fontFeatureSettings = "tnum",
                    )
                ) {
                    append(parts.fraction)
                }
            }
        },
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
private fun GroupCard(
    group: GroupSummaryDto,
    coverUrl: String?,
    isPinning: Boolean,
    onTogglePin: () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val hk = LocalHisaabColors.current
    val settled = group.myNetBalance == 0L
    val positive = group.myNetBalance > 0L
    val pinned = group.isPinned

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(hk.card)
            .border(
                width = if (pinned) 1.5.dp else 1.dp,
                color = if (pinned) hk.brass else hk.border,
                shape = RoundedCornerShape(20.dp),
            )
            .clickable(onClick = onClick),
    ) {
        if (!coverUrl.isNullOrBlank()) {
            val context = LocalContext.current
            val coverRequest = remember(coverUrl) {
                ImageRequest.Builder(context)
                    .data(coverUrl)
                    .size(CoverImageCompressor.FALLBACK_WIDTH, CoverImageCompressor.FALLBACK_HEIGHT)
                    .crossfade(false)
                    .build()
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(CoverImageCompressor.COVER_ASPECT_RATIO)
                    .background(hk.cardAlt),
            ) {
                AsyncImage(
                    model = coverRequest,
                    contentDescription = "${group.name} cover",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Black.copy(alpha = 0.15f), Color.Black.copy(alpha = 0.45f))
                            )
                        )
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(10.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(if (pinned) Color(0xFFE8B546) else Color.Black.copy(alpha = 0.50f))
                        .border(
                            1.dp,
                            if (pinned) Color(0xFFF6D277) else Color.White.copy(alpha = 0.25f),
                            RoundedCornerShape(999.dp),
                        )
                        .clickable(enabled = !isPinning, onClick = onTogglePin)
                        .padding(horizontal = if (pinned) 9.dp else 7.dp, vertical = 4.dp),
                ) {
                    Icon(
                        imageVector = if (pinned) Icons.Rounded.PushPin else Icons.Outlined.PushPin,
                        contentDescription = if (pinned) "Unpin group" else "Pin group",
                        tint = if (pinned) Color(0xFF210C05) else Color.White,
                        modifier = Modifier.size(14.dp),
                    )
                    if (pinned) {
                        Text(
                            text = "Pinned",
                            color = Color(0xFF210C05),
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                        )
                    }
                }
                Text(
                    text = group.currencyCode,
                    color = Color.White,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(10.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(Color.Black.copy(alpha = 0.55f))
                        .padding(horizontal = 10.dp, vertical = 3.dp),
                )
            }
        }

        Column(Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top,
            ) {
                Column(Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = group.name,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 16.sp,
                            color = hk.inkPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (pinned && coverUrl.isNullOrBlank()) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(hk.brassSoft)
                                    .border(1.dp, hk.brass.copy(alpha = 0.6f), RoundedCornerShape(999.dp))
                                    .padding(horizontal = 6.dp, vertical = 2.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.PushPin,
                                    contentDescription = null,
                                    tint = hk.brassText,
                                    modifier = Modifier.size(10.dp),
                                )
                                Text(
                                    text = "Pinned",
                                    fontSize = 9.5.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = hk.brassText,
                                )
                            }
                        }
                    }
                    if (group.description.isNotBlank()) {
                        Text(
                            text = group.description,
                            fontSize = 12.sp,
                            color = hk.inkMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                if (coverUrl.isNullOrBlank()) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(30.dp)
                                .clip(RoundedCornerShape(9.dp))
                                .background(if (pinned) hk.brassSoft else hk.cardAlt)
                                .border(
                                    1.dp,
                                    if (pinned) hk.brass.copy(alpha = 0.7f) else hk.border,
                                    RoundedCornerShape(9.dp),
                                )
                                .clickable(enabled = !isPinning, onClick = onTogglePin),
                        ) {
                            Icon(
                                imageVector = if (pinned) Icons.Rounded.PushPin else Icons.Outlined.PushPin,
                                contentDescription = if (pinned) "Unpin group" else "Pin group",
                                tint = if (pinned) hk.brassText else hk.inkMuted,
                                modifier = Modifier.size(15.dp),
                            )
                        }
                        Text(
                            text = group.currencyCode,
                            color = hk.crimsonText,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(hk.cardAlt)
                                .border(1.dp, hk.border, RoundedCornerShape(999.dp))
                                .padding(horizontal = 9.dp, vertical = 3.dp),
                        )
                    }
                }
            }

            Spacer(Modifier.height(14.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom,
            ) {
                Column {
                    Text(
                        text = when {
                            settled -> "STATUS"
                            positive -> "YOU ARE OWED"
                            else -> "YOU OWE"
                        },
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = hk.inkMuted,
                    )
                    if (settled) {
                        Text(
                            text = "All settled",
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            color = hk.inkMuted,
                        )
                    } else {
                        StyledAmountText(
                            minor = kotlin.math.abs(group.myNetBalance),
                            currencyCode = group.currencyCode,
                            color = if (positive) hk.settledText else hk.crimsonText,
                            wholeSizeSp = 20f,
                        )
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (group.pendingSettlementsCount > 0) {
                        Text(
                            "${group.pendingSettlementsCount} pending",
                            color = hk.brassText,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(hk.brassSoft)
                                .padding(horizontal = 8.dp, vertical = 3.dp),
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Group, null, tint = hk.inkMuted, modifier = Modifier.size(HisaabSizes.iconInline))
                        Spacer(Modifier.width(4.dp))
                        Text("${group.memberCount}", fontSize = 12.sp, color = hk.inkMuted, fontWeight = FontWeight.SemiBold)
                    }
                    Icon(Icons.AutoMirrored.Rounded.ArrowForward, null, tint = hk.crimsonText, modifier = Modifier.size(HisaabSizes.iconInline))
                }
            }
        }
    }
}

@Composable
fun CreateGroupScreen(
    api: ApiClient,
    onDismiss: () -> Unit,
    onCreated: (String) -> Unit,
) {
    val hk = LocalHisaabColors.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var name by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var currencyCode by remember { mutableStateOf("NPR") }
    var autoConfirm by remember { mutableStateOf(false) }
    var pendingCropUri by remember { mutableStateOf<Uri?>(null) }
    var croppedCover by remember { mutableStateOf<CompressedCoverImage?>(null) }
    var submitting by remember { mutableStateOf(false) }
    var uploadingCover by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri -> if (uri != null) pendingCropUri = uri }

    androidx.activity.compose.BackHandler(enabled = submitting) {}
    Scaffold(
        containerColor = hk.canvas,
        modifier = Modifier.imePadding(),
        topBar = {
            Row(
                Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(enabled = !submitting, onClick = onDismiss, modifier = Modifier.size(HisaabSizes.touchTarget)) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = hk.inkPrimary, modifier = Modifier.size(HisaabSizes.iconNav))
                }
                Text("New Group", fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, color = hk.inkPrimary)
            }
        },
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            Text("A place for shared plans and expenses.", color = hk.inkSecondary, fontSize = 14.sp)
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (error != null) {
                    Text(error!!, color = hk.crimsonText, fontSize = 12.sp)
                }
                if (croppedCover != null) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(CoverImageCompressor.COVER_ASPECT_RATIO)
                            .clip(RoundedCornerShape(12.dp))
                            .border(1.dp, hk.border, RoundedCornerShape(12.dp)),
                    ) {
                        AsyncImage(
                            model = croppedCover!!.bytes,
                            contentDescription = "Selected cover preview",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                        if (uploadingCover) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(Color.Black.copy(alpha = 0.48f)),
                                contentAlignment = Alignment.Center,
                            ) {
                                CircularProgressIndicator(
                                    color = Color.White,
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.size(22.dp),
                                )
                            }
                        }
                    }
                }
                OutlinedButton(
                    enabled = !submitting,
                    onClick = {
                        photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(Icons.Rounded.Image, null, tint = hk.crimsonText, modifier = Modifier.size(HisaabSizes.iconButton))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        if (croppedCover != null) "Change Cover Photo" else "Add Cover Photo (Optional)",
                        color = hk.inkPrimary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    enabled = !submitting,
                    label = { Text("Group Name") },
                    placeholder = { Text("e.g. Pokhara Road Trip") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    enabled = !submitting,
                    label = { Text("Description (optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    listOf("NPR", "INR", "USD", "EUR").forEach { code ->
                        FilterChip(
                            selected = currencyCode == code,
                            onClick = { currencyCode = code },
                            enabled = !submitting,
                            label = { Text(code, fontSize = 12.sp) },
                        )
                    }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(Modifier.weight(1f).padding(end = 12.dp)) {
                        Text("Auto-confirm settlements", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = hk.inkPrimary)
                        Text("Confirm recorded payments without receiver approval.", fontSize = 12.sp, color = hk.inkSecondary)
                    }
                    AutoConfirmSwitch(checked = autoConfirm, onCheckedChange = { autoConfirm = it }, enabled = !submitting)
                }
            }
            Button(
                modifier = Modifier.fillMaxWidth().heightIn(min = 54.dp),
                enabled = !submitting && name.isNotBlank(),
                colors = ButtonDefaults.buttonColors(containerColor = hk.crimson, contentColor = Color.White),
                onClick = {
                    submitting = true
                    error = null
                    scope.launch {
                        try {
                            val res = api.createGroup(
                                name = name.trim(),
                                description = description.trim(),
                                currencyCode = currencyCode,
                                autoConfirmSettlements = autoConfirm,
                            )
                            val cover = croppedCover
                            if (cover != null) {
                                uploadingCover = true
                                runCatching {
                                    api.uploadGroupCover(res.group.id, cover.bytes, cover.mimeType)
                                }
                                uploadingCover = false
                            }
                            onCreated(res.group.id)
                        } catch (e: Exception) {
                            error = e.message ?: "Failed to create group"
                        } finally {
                            uploadingCover = false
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
                        if (uploadingCover) "Uploading cover..." else "Creating...",
                        fontWeight = FontWeight.Bold,
                    )
                } else {
                    Text("Create Group", fontWeight = FontWeight.Bold)
                }
            }
        }
    }

    val cropUri = pendingCropUri
    if (cropUri != null) {
        CoverCropDialog(
            imageUri = cropUri,
            confirmLabel = "Use Cover",
            onDismiss = { pendingCropUri = null },
            onCropped = { compressed ->
                croppedCover = compressed
                pendingCropUri = null
            },
        )
    }
}
