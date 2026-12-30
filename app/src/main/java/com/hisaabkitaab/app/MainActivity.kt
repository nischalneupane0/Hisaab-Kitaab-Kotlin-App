package com.hisaabkitaab.app

import android.app.UiModeManager
import android.content.Intent
import android.graphics.Color as AndroidColor
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.*
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.hisaabkitaab.app.core.date.CalendarSystem
import com.hisaabkitaab.app.data.model.NotificationDto
import com.hisaabkitaab.app.data.model.UserDto
import com.hisaabkitaab.app.data.remote.ApiException
import com.hisaabkitaab.app.ui.auth.AuthScreen
import com.hisaabkitaab.app.ui.dashboard.DashboardScreen
import com.hisaabkitaab.app.ui.group.GroupDetailScreen
import com.hisaabkitaab.app.ui.join.JoinGroupScreen
import com.hisaabkitaab.app.ui.qr.QrScannerScreen
import com.hisaabkitaab.app.ui.theme.HisaabKitaabTheme
import com.hisaabkitaab.app.ui.theme.LocalCalendarSystem
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private var pendingJoinCode = mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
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
                    if (sessionStore.getCalendarSystem() == "BS") CalendarSystem.BS else CalendarSystem.AD
                )
            }
            val isDark = when (themePref) {
                "dark" -> true
                "light" -> false
                else -> systemDark
            }

            // Update system status bar & nav bar icons once per theme change (never inside SideEffect during animations)
            LaunchedEffect(isDark) {
                enableEdgeToEdge(
                    statusBarStyle = if (isDark) {
                        SystemBarStyle.dark(AndroidColor.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
                    },
                    navigationBarStyle = if (isDark) {
                        SystemBarStyle.dark(AndroidColor.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
                    },
                )
            }

            // Sync OS per-app night mode AFTER the 460ms Compose transition completes so it never causes a mid-animation snap
            LaunchedEffect(themeToggleTick) {
                if (themeToggleTick > 0) {
                    delay(520L)
                    syncAppNightMode(themePref)
                }
            }

            var currentUser by remember {
                mutableStateOf<UserDto?>(
                    if (sessionStore.getAccessToken() != null) sessionStore.getCachedUser() else null
                )
            }
            var notifications by remember { mutableStateOf<List<NotificationDto>>(emptyList()) }
            var unreadCount by remember { mutableIntStateOf(0) }

            val navController = rememberNavController()
            val scope = rememberCoroutineScope()

            fun refreshNotifications() {
                if (sessionStore.getAccessToken() == null) return
                scope.launch {
                    runCatching {
                        val res = api.listNotifications()
                        notifications = res.notifications
                        unreadCount = res.unreadCount
                    }
                }
            }

            // Silent background verification of stateless persistent JWT (never signs out on network error)
            LaunchedEffect(Unit) {
                if (sessionStore.getAccessToken() != null) {
                    try {
                        val res = api.me()
                        currentUser = res.user
                        sessionStore.saveCachedUser(res.user)
                        unreadCount = res.unreadNotificationsCount
                        refreshNotifications()
                    } catch (e: ApiException) {
                        if (e.statusCode == 401) {
                            sessionStore.clearAuth()
                            cacheStore.clearAll()
                            currentUser = null
                        }
                    } catch (_: Throwable) {
                        // Offline: keep cached user signed in
                    }
                }
            }

            // Navigate if opened from an invite deep link
            val deepCode by pendingJoinCode
            LaunchedEffect(deepCode) {
                if (!deepCode.isNullOrBlank()) {
                    navController.navigate("join/$deepCode")
                    pendingJoinCode.value = null
                }
            }

            CompositionLocalProvider(LocalCalendarSystem provides calendarSystem) {
            HisaabKitaabTheme(darkTheme = isDark) {
                val startDest = if (currentUser != null) "dashboard" else "auth"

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
                    composable("auth") {
                        AuthScreen(
                            api = api,
                            isDark = isDark,
                            onToggleTheme = {
                                val next = if (isDark) "light" else "dark"
                                themePref = next
                                sessionStore.setThemeMode(next)
                                themeToggleTick++
                            },
                            onSignedIn = { user, token, _ ->
                                sessionStore.saveAccessToken(token)
                                sessionStore.saveCachedUser(user)
                                currentUser = user
                                refreshNotifications()
                                navController.navigate("dashboard") {
                                    popUpTo("auth") { inclusive = true }
                                }
                            },
                        )
                    }

                    composable("dashboard") {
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
                                    scope.launch {
                                        runCatching { api.markNotificationRead(id) }
                                        notifications = notifications.map { if (it.id == id) it.copy(isRead = true) else it }
                                        unreadCount = (unreadCount - 1).coerceAtLeast(0)
                                    }
                                },
                                onMarkAllNotificationsRead = {
                                    scope.launch {
                                        runCatching { api.markAllNotificationsRead() }
                                        notifications = notifications.map { it.copy(isRead = true) }
                                        unreadCount = 0
                                    }
                                },
                                onOpenGroup = { groupId, receiptId ->
                                    val suffix = if (!receiptId.isNullOrBlank()) "?receipt=$receiptId" else ""
                                    navController.navigate("group/$groupId$suffix")
                                },
                                onOpenQrScanner = { navController.navigate("qr") },
                                onJoinCode = { code -> navController.navigate("join/$code") },
                                onLogout = {
                                    scope.launch {
                                        api.logout()
                                        sessionStore.clearAuth()
                                        cacheStore.clearAll()
                                        currentUser = null
                                        notifications = emptyList()
                                        unreadCount = 0
                                        navController.navigate("auth") {
                                            popUpTo(0) { inclusive = true }
                                        }
                                    }
                                },
                            )
                        }
                    }

                    composable(
                        route = "group/{groupId}?receipt={receipt}",
                        arguments = listOf(
                            navArgument("groupId") { type = NavType.StringType },
                            navArgument("receipt") {
                                type = NavType.StringType
                                nullable = true
                                defaultValue = null
                            },
                        ),
                    ) { entry ->
                        val gId = entry.arguments?.getString("groupId").orEmpty()
                        val rId = entry.arguments?.getString("receipt")
                        GroupDetailScreen(
                            api = api,
                            cacheStore = cacheStore,
                            groupId = gId,
                            initialReceiptId = rId,
                            onBack = { navController.popBackStack() },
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
                            onJoined = { groupId ->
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
                }
            }
            }
        }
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
        val data = intent?.data ?: return
        val segments = data.pathSegments
        if (segments.size >= 2 && segments[0].equals("join", ignoreCase = true)) {
            pendingJoinCode.value = segments[1].uppercase()
        }
    }
}
