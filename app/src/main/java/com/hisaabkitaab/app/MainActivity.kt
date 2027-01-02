package com.hisaabkitaab.app

import android.Manifest
import android.app.UiModeManager
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color as AndroidColor
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.compose.foundation.background
import com.hisaabkitaab.app.ui.theme.LocalHisaabColors
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.hisaabkitaab.app.core.date.CalendarSystem
import com.hisaabkitaab.app.core.network.NetworkMonitor
import com.hisaabkitaab.app.core.security.SecurityValidators
import com.hisaabkitaab.app.data.model.NotificationDto
import com.hisaabkitaab.app.data.model.UserDto
import com.hisaabkitaab.app.data.remote.ApiException
import com.hisaabkitaab.app.push.HisaabPushManager
import com.hisaabkitaab.app.ui.auth.AuthScreen
import com.hisaabkitaab.app.ui.dashboard.CreateGroupScreen
import com.hisaabkitaab.app.ui.auth.SignInMotion
import com.hisaabkitaab.app.ui.components.LocalToastController
import com.hisaabkitaab.app.ui.components.ToastKind
import com.hisaabkitaab.app.ui.components.TopToastController
import com.hisaabkitaab.app.ui.components.TopToastOverlay
import com.hisaabkitaab.app.ui.dashboard.DashboardScreen
import com.hisaabkitaab.app.ui.group.GroupDetailScreen
import com.hisaabkitaab.app.ui.group.GroupSettingsScreen
import com.hisaabkitaab.app.ui.join.JoinGroupScreen
import com.hisaabkitaab.app.ui.profile.MyPaymentQrsScreen
import com.hisaabkitaab.app.ui.qr.QrScannerScreen
import com.hisaabkitaab.app.ui.theme.HisaabKitaabTheme
import com.hisaabkitaab.app.ui.theme.LocalCalendarSystem
import com.hisaabkitaab.app.ui.theme.LocalIsOnline
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val networkMonitor by lazy { NetworkMonitor(this) }

    private data class PendingPushNavigation(
        val groupId: String,
        val targetTab: String? = null,
        val expenseId: String? = null,
        val receiptId: String? = null,
        val nonce: Long = System.nanoTime(),
    )

    private var pendingJoinCode = mutableStateOf<String?>(null)
    private var pendingPushNav = mutableStateOf<PendingPushNavigation?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        // Leave the launch artwork in the system's starting window only.
        setTheme(R.style.Theme_HisaabKitaab)
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.auto(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT),
        )
        // Disable OS contrast scrim on bottom nav bar so Compose's smooth dark<->light fade extends seamlessly to the very bottom
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isNavigationBarContrastEnforced = false
            window.isStatusBarContrastEnforced = false
        }
        // Hide financial balances from the Recent Apps switcher thumbnail without blocking user receipt screenshots
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            setRecentsScreenshotEnabled(false)
        }
        handleDeepLink(intent)

        val app = application as HisaabKitaabApp
        val sessionStore = app.sessionStore
        val cacheStore = app.cacheStore
        val api = app.apiClient

        // Sync saved in-app Light/Dark mode with Android OS on launch
        val initialThemePref = sessionStore.getThemeMode()
        syncAppNightMode(initialThemePref)

        setContent {
            val systemDark = isSystemInDarkTheme()
            var themePref by remember { mutableStateOf(initialThemePref) }
            var themeToggleTick by remember { mutableIntStateOf(0) }
            var calendarSystem by remember {
                mutableStateOf(
                    if (sessionStore.getCalendarSystem() == "AD") CalendarSystem.AD else CalendarSystem.BS
                )
            }
            val isDark = when (themePref) {
                "dark" -> true
                "light" -> false
                else -> systemDark
            }

            val isOnline by networkMonitor.isOnline.collectAsState()
            val cachedNotifs = remember { cacheStore.getNotifications() }
            var currentUser by remember {
                mutableStateOf<UserDto?>(
                    if (sessionStore.getAccessToken() != null) sessionStore.getCachedUser() else null
                )
            }
            var notifications by remember { mutableStateOf(cachedNotifs?.notifications ?: emptyList()) }
            var unreadCount by remember { mutableIntStateOf(cachedNotifs?.unreadCount ?: 0) }

            val navController = rememberNavController()
            val scope = rememberCoroutineScope()
            val toastController = remember { TopToastController() }

            val notificationPermissionLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.RequestPermission(),
            ) { granted ->
                if (granted && sessionStore.getAccessToken() != null) {
                    scope.launch {
                        HisaabPushManager.syncTokenWithBackend(this@MainActivity, api, sessionStore)
                    }
                }
            }

            // Ask for OS Notification permission (Android 13+) and sync FCM token AFTER first frames settle
            LaunchedEffect(currentUser?.id) {
                if (currentUser != null && sessionStore.getAccessToken() != null) {
                    delay(900L)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        val granted = ContextCompat.checkSelfPermission(
                            this@MainActivity,
                            Manifest.permission.POST_NOTIFICATIONS,
                        ) == PackageManager.PERMISSION_GRANTED
                        if (!granted) {
                            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        }
                    }
                    HisaabPushManager.syncTokenWithBackend(this@MainActivity, api, sessionStore)
                }
            }

            fun refreshNotifications() {
                if (sessionStore.getAccessToken() == null || !isOnline) return
                scope.launch {
                    runCatching {
                        val res = api.listNotifications()
                        notifications = res.notifications
                        unreadCount = res.unreadCount
                        cacheStore.saveNotifications(res.notifications, res.unreadCount)
                    }
                }
            }

            // Silent staggered verification of stateless persistent JWT (re-runs smoothly when coming back online)
            LaunchedEffect(isOnline) {
                if (isOnline && sessionStore.getAccessToken() != null) {
                    delay(250L)
                    try {
                        val res = api.me()
                        currentUser = res.user
                        if (navController.currentDestination?.route == "auth") {
                            navController.navigate("dashboard") {
                                popUpTo("auth") { inclusive = true }
                                launchSingleTop = true
                            }
                        }
                        withContext(Dispatchers.IO) { sessionStore.saveCachedUser(res.user) }
                        unreadCount = res.unreadNotificationsCount
                        refreshNotifications()
                    } catch (e: ApiException) {
                        if (e.statusCode == 401) {
                            app.clearAllUserData()
                            currentUser = null
                            notifications = emptyList()
                            unreadCount = 0
                            if (navController.currentDestination?.route != "auth") {
                                navController.navigate("auth") { popUpTo(0) { inclusive = true } }
                            }
                        }
                    } catch (_: Throwable) {
                        // Offline: keep cached user signed in
                    }
                }
            }

            CompositionLocalProvider(
                LocalCalendarSystem provides calendarSystem,
                LocalIsOnline provides isOnline,
                LocalToastController provides toastController,
            ) {
            HisaabKitaabTheme(darkTheme = isDark) {
                val rootHk = LocalHisaabColors.current
                val visualDark = rootHk.isDark

                // Flip system status & navigation bar icon luminance right when darkProgress crosses 0.5
                // (works seamlessly for both live switch dragging and tap animations!)
                LaunchedEffect(visualDark) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        window.isNavigationBarContrastEnforced = false
                        @Suppress("DEPRECATION")
                        window.isStatusBarContrastEnforced = false
                    }
                    @Suppress("DEPRECATION")
                    window.navigationBarColor = AndroidColor.TRANSPARENT
                    @Suppress("DEPRECATION")
                    window.statusBarColor = AndroidColor.TRANSPARENT
                    val controller = WindowCompat.getInsetsController(window, window.decorView)
                    controller.isAppearanceLightStatusBars = !visualDark
                    controller.isAppearanceLightNavigationBars = !visualDark
                }

                // Changing the graph's start destination during login interrupts its enter transition.
                val startDest = remember { if (currentUser != null) "dashboard" else "auth" }

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(rootHk.canvas),
                ) {
                NavHost(
                    navController = navController,
                    startDestination = startDest,
                    enterTransition = {
                        slideIntoContainer(
                            towards = AnimatedContentTransitionScope.SlideDirection.Start,
                            animationSpec = tween(280, easing = FastOutSlowInEasing),
                            initialOffset = { it / 5 },
                        ) + fadeIn(animationSpec = tween(240, easing = FastOutSlowInEasing))
                    },
                    exitTransition = {
                        slideOutOfContainer(
                            towards = AnimatedContentTransitionScope.SlideDirection.Start,
                            animationSpec = tween(280, easing = FastOutSlowInEasing),
                            targetOffset = { it / 8 },
                        ) + fadeOut(animationSpec = tween(200, easing = FastOutSlowInEasing))
                    },
                    popEnterTransition = {
                        slideIntoContainer(
                            towards = AnimatedContentTransitionScope.SlideDirection.End,
                            animationSpec = tween(280, easing = FastOutSlowInEasing),
                            initialOffset = { it / 5 },
                        ) + fadeIn(animationSpec = tween(240, easing = FastOutSlowInEasing))
                    },
                    popExitTransition = {
                        slideOutOfContainer(
                            towards = AnimatedContentTransitionScope.SlideDirection.End,
                            animationSpec = tween(280, easing = FastOutSlowInEasing),
                            targetOffset = { it / 6 },
                        ) + fadeOut(animationSpec = tween(200, easing = FastOutSlowInEasing))
                    },
                ) {
                    composable(
                        "auth",
                        exitTransition = {
                            if (targetState.destination.route == "dashboard") {
                                fadeOut(tween(SignInMotion.ExitMs, easing = FastOutSlowInEasing))
                            } else null
                        },
                    ) {
                        AuthScreen(
                            api = api,
                            isDark = isDark,
                            onToggleTheme = {
                                val next = if (isDark) "light" else "dark"
                                themePref = next
                                sessionStore.setThemeMode(next)
                                themeToggleTick++
                            },
                            onSignedIn = { user, token, claimedCount ->
                                withContext(Dispatchers.IO) {
                                    sessionStore.saveAccessToken(token)
                                    sessionStore.saveCachedUser(user)
                                }
                                currentUser = user
                                navController.navigate("dashboard") {
                                    popUpTo("auth") { inclusive = true }
                                    launchSingleTop = true
                                }
                                refreshNotifications()
                                scope.launch {
                                    delay(SignInMotion.EnterMs.toLong())
                                    if (currentUser?.id == user.id && navController.currentDestination?.route == "dashboard") {
                                        toastController.show(
                                            title = "Welcome, ${user.name.substringBefore(" ")}!",
                                            body = if (claimedCount > 0) "Linked $claimedCount invited group(s) automatically." else null,
                                            kind = ToastKind.SUCCESS,
                                        )
                                    }
                                }
                            },
                        )
                    }

                    composable(
                        "dashboard",
                        enterTransition = {
                            if (initialState.destination.route == "auth") {
                                fadeIn(tween(SignInMotion.EnterMs, easing = LinearOutSlowInEasing)) +
                                    slideInVertically(tween(SignInMotion.EnterMs, easing = LinearOutSlowInEasing)) {
                                        height -> height / 45
                                    }
                            } else null
                        },
                    ) {
                        val user = currentUser
                        if (user == null) {
                            LaunchedEffect(Unit) {
                                navController.navigate("auth") { popUpTo(0) { inclusive = true } }
                            }
                        } else {
                            DashboardScreen(
                                api = api,
                                cacheStore = cacheStore,
                                user = user,
                                isDark = isDark,
                                notifications = notifications,
                                unreadCount = unreadCount,
                                onToggleTheme = {
                                    val next = if (isDark) "light" else "dark"
                                    themePref = next
                                    sessionStore.setThemeMode(next)
                                    themeToggleTick++
                                },
                                calendarSystem = calendarSystem,
                                onSelectCalendar = { nextCal ->
                                    calendarSystem = nextCal
                                    sessionStore.setCalendarSystem(nextCal.name)
                                },
                                onRefreshNotifications = { refreshNotifications() },
                                onMarkNotificationRead = { id ->
                                    if (!isOnline) {
                                        toastController.show("You're offline", "Reconnect to update notification status.", ToastKind.INFO)
                                    } else {
                                        scope.launch {
                                            runCatching { api.markNotificationRead(id) }
                                            notifications = notifications.map { if (it.id == id) it.copy(isRead = true) else it }
                                            unreadCount = (unreadCount - 1).coerceAtLeast(0)
                                            cacheStore.saveNotifications(notifications, unreadCount)
                                        }
                                    }
                                },
                                onMarkAllNotificationsRead = {
                                    if (!isOnline) {
                                        toastController.show("You're offline", "Reconnect to mark notifications as read.", ToastKind.INFO)
                                    } else {
                                        scope.launch {
                                            runCatching { api.markAllNotificationsRead() }
                                            notifications = notifications.map { it.copy(isRead = true) }
                                            unreadCount = 0
                                            cacheStore.saveNotifications(notifications, 0)
                                            toastController.show("All caught up", "Notifications marked as read.", ToastKind.INFO)
                                        }
                                    }
                                },
                                onOpenGroup = { groupId, receiptId, tab, expenseId ->
                                    val params = buildList {
                                        if (!receiptId.isNullOrBlank()) add("receipt=$receiptId")
                                        if (!tab.isNullOrBlank()) add("tab=$tab")
                                        if (!expenseId.isNullOrBlank()) add("expense=$expenseId")
                                        if (!receiptId.isNullOrBlank() || !tab.isNullOrBlank() || !expenseId.isNullOrBlank()) {
                                            add("nonce=${System.nanoTime()}")
                                        }
                                    }
                                    val suffix = if (params.isNotEmpty()) "?${params.joinToString("&")}" else ""
                                    navController.navigate("group/$groupId$suffix")
                                },
                                onCreateGroup = { navController.navigate("create-group") },
                                onOpenQrScanner = { navController.navigate("qr") },
                                onOpenMyPaymentQrs = { navController.navigate("profile/payment-qrs") },
                                onJoinCode = { code -> navController.navigate("join/$code") },
                                onLogout = {
                                    scope.launch {
                                        HisaabPushManager.unregisterTokenOnLogout(
                                            this@MainActivity,
                                            api,
                                            sessionStore,
                                        )
                                        api.logout()
                                        app.clearAllUserData()
                                        currentUser = null
                                        notifications = emptyList()
                                        unreadCount = 0
                                        toastController.show("Signed out", "You have been signed out on this device.", ToastKind.INFO)
                                        navController.navigate("auth") {
                                            popUpTo(0) { inclusive = true }
                                        }
                                    }
                                },
                            )
                        }
                    }

                    composable(
                        route = "group/{groupId}?receipt={receipt}&tab={tab}&expense={expense}&nonce={nonce}",
                        arguments = listOf(
                            navArgument("groupId") { type = NavType.StringType },
                            navArgument("receipt") {
                                type = NavType.StringType
                                nullable = true
                                defaultValue = null
                            },
                            navArgument("tab") {
                                type = NavType.StringType
                                nullable = true
                                defaultValue = null
                            },
                            navArgument("expense") {
                                type = NavType.StringType
                                nullable = true
                                defaultValue = null
                            },
                            navArgument("nonce") {
                                type = NavType.LongType
                                defaultValue = 0L
                            },
                        ),
                    ) { entry ->
                        val gId = entry.arguments?.getString("groupId").orEmpty()
                        val rId = entry.arguments?.getString("receipt")
                        val tabArg = entry.arguments?.getString("tab")
                        val expId = entry.arguments?.getString("expense")
                        val nonce = entry.arguments?.getLong("nonce") ?: 0L
                        GroupDetailScreen(
                            api = api,
                            cacheStore = cacheStore,
                            groupId = gId,
                            initialReceiptId = rId,
                            initialTab = tabArg,
                            initialExpenseId = expId,
                            onRefreshNotifications = { refreshNotifications() },
                            focusNonce = nonce,
                            onBack = { navController.popBackStack() },
                            onOpenSettings = { navController.navigate("group/$gId/settings") },
                        )
                    }

                    composable("create-group") {
                        CreateGroupScreen(
                            api = api,
                            onDismiss = { navController.popBackStack() },
                            onCreated = { groupId ->
                                navController.navigate("group/$groupId") {
                                    popUpTo("create-group") { inclusive = true }
                                }
                                toastController.show("Group created!", "Invite friends or add your first expense.", ToastKind.SUCCESS)
                            },
                        )
                    }

                    composable(
                        route = "group/{groupId}/settings",
                        arguments = listOf(navArgument("groupId") { type = NavType.StringType }),
                    ) { entry ->
                        val gId = entry.arguments?.getString("groupId").orEmpty()
                        GroupSettingsScreen(
                            api = api,
                            cacheStore = cacheStore,
                            groupId = gId,
                            onBack = { navController.popBackStack() },
                            onGroupRemoved = {
                                navController.navigate("dashboard") {
                                    popUpTo("dashboard") { inclusive = true }
                                }
                            },
                        )
                    }

                    composable(
                        route = "join/{code}",
                        arguments = listOf(navArgument("code") { type = NavType.StringType }),
                    ) { entry ->
                        val code = entry.arguments?.getString("code").orEmpty()
                        JoinGroupScreen(
                            api = api,
                            code = code,
                            isSignedIn = currentUser != null,
                            onBack = { navController.popBackStack() },
                            onNeedSignIn = { navController.navigate("auth") },
                            onOpenGroup = { groupId ->
                                navController.navigate("group/$groupId") {
                                    popUpTo("dashboard")
                                }
                            },
                            onJoined = { groupId ->
                                toastController.show("Joined group!", "You're now part of the circle.", ToastKind.SUCCESS)
                                navController.navigate("group/$groupId") {
                                    popUpTo("dashboard")
                                }
                            },
                        )
                    }

                    composable("qr") {
                        QrScannerScreen(
                            onBack = { navController.popBackStack() },
                            onCodeScanned = { code ->
                                navController.navigate("join/$code") {
                                    popUpTo("qr") { inclusive = true }
                                }
                            },
                        )
                    }

                    composable("profile/payment-qrs") {
                        val user = currentUser
                        if (user == null) {
                            LaunchedEffect(Unit) {
                                navController.navigate("auth") { popUpTo(0) { inclusive = true } }
                            }
                        } else {
                            MyPaymentQrsScreen(
                                api = api,
                                cacheStore = cacheStore,
                                user = user,
                                onUserUpdated = { updated ->
                                    currentUser = updated
                                    cacheStore.patchUserAvatarInCachedGroups(updated.id, updated.avatarUrl)
                                    scope.launch(Dispatchers.IO) {
                                        sessionStore.saveCachedUser(updated)
                                    }
                                },
                                onBack = { navController.popBackStack() },
                            )
                        }
                    }
                }

                // Handle deep links & OS push notification taps AFTER NavHost attaches its graph
                val deepCode by pendingJoinCode
                LaunchedEffect(deepCode) {
                    if (!deepCode.isNullOrBlank()) {
                        while (navController.currentDestination == null) {
                            delay(25L)
                        }
                        navController.navigate("join/$deepCode")
                        pendingJoinCode.value = null
                    }
                }

                val pushNav by pendingPushNav
                LaunchedEffect(pushNav, currentUser?.id) {
                    val target = pushNav ?: return@LaunchedEffect
                    if (currentUser != null) {
                        while (navController.currentDestination == null) {
                            delay(25L)
                        }
                        val params = buildList {
                            if (!target.receiptId.isNullOrBlank()) add("receipt=${target.receiptId}")
                            if (!target.targetTab.isNullOrBlank()) add("tab=${target.targetTab}")
                            if (!target.expenseId.isNullOrBlank()) add("expense=${target.expenseId}")
                            add("nonce=${target.nonce}")
                        }
                        val route = "group/${target.groupId}?${params.joinToString("&")}"
                        navController.navigate(route) {
                            popUpTo("dashboard") { inclusive = false }
                        }
                        pendingPushNav.value = null
                    }
                }

                // Global top-sliding, 3-second auto-dismiss, left/right swipeable notification banner
                TopToastOverlay(
                    controller = toastController,
                    modifier = Modifier.align(Alignment.TopCenter),
                )
                }
            }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        networkMonitor.start()
    }

    override fun onStop() {
        networkMonitor.stop()
        super.onStop()
        // Sync OS per-app night mode while backgrounded so next cold splash matches saved theme
        // without causing any mid-screen or bottom-bar flash during an in-app toggle.
        val app = application as HisaabKitaabApp
        syncAppNightMode(app.sessionStore.getThemeMode())
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleDeepLink(intent)
    }

    private fun syncAppNightMode(themeMode: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val uiModeManager = getSystemService(UiModeManager::class.java) ?: return
            val target = when (themeMode) {
                "dark" -> UiModeManager.MODE_NIGHT_YES
                "light" -> UiModeManager.MODE_NIGHT_NO
                else -> UiModeManager.MODE_NIGHT_AUTO
            }
            uiModeManager.setApplicationNightMode(target)
        }
    }

    private fun handleDeepLink(intent: Intent?) {
        if (intent == null) return
        val pushGroupId = SecurityValidators.sanitizeEntityId(
            intent.getStringExtra(HisaabPushManager.EXTRA_GROUP_ID)
        )
        if (pushGroupId != null) {
            pendingPushNav.value = PendingPushNavigation(
                groupId = pushGroupId,
                targetTab = SecurityValidators.sanitizeGroupTab(
                    intent.getStringExtra(HisaabPushManager.EXTRA_TARGET_TAB)
                ),
                expenseId = SecurityValidators.sanitizeEntityId(
                    intent.getStringExtra(HisaabPushManager.EXTRA_EXPENSE_ID)
                ),
                receiptId = SecurityValidators.sanitizeEntityId(
                    intent.getStringExtra(HisaabPushManager.EXTRA_RECEIPT_ID)
                ),
                nonce = System.nanoTime(),
            )
            intent.removeExtra(HisaabPushManager.EXTRA_GROUP_ID)
            intent.removeExtra(HisaabPushManager.EXTRA_TARGET_TAB)
            intent.removeExtra(HisaabPushManager.EXTRA_EXPENSE_ID)
            intent.removeExtra(HisaabPushManager.EXTRA_RECEIPT_ID)
            return
        }

        val data = intent.data ?: return
        val segments = data.pathSegments
        if (segments.size >= 2 && segments[0].equals("join", ignoreCase = true)) {
            val safeCode = SecurityValidators.sanitizeInviteCode(segments[1])
            if (safeCode != null) {
                pendingJoinCode.value = safeCode
            }
        }
    }
}
