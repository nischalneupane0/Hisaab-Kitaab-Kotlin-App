package com.hisaabkitaab.app.ui.auth

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.hisaabkitaab.app.BuildConfig
import com.hisaabkitaab.app.R
import com.hisaabkitaab.app.data.model.UserDto
import com.hisaabkitaab.app.data.remote.ApiClient
import com.hisaabkitaab.app.data.remote.ApiException
import com.hisaabkitaab.app.ui.components.AnimatedThemeSwitch
import com.hisaabkitaab.app.ui.components.LocalToastController
import com.hisaabkitaab.app.ui.components.ToastKind
import com.hisaabkitaab.app.ui.theme.HisaabSizes
import com.hisaabkitaab.app.ui.theme.LocalHisaabColors
import com.hisaabkitaab.app.ui.theme.LocalIsOnline
import com.hisaabkitaab.app.ui.theme.PlusJakartaSansFamily
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.IOException

internal object SignInMotion {
    const val SwapMs = 150
    const val ProgressDelayMs = 300L
    const val EnterMs = 260
    const val ExitMs = 180
}

private enum class SignInPhase { Ready, Choosing, Verifying, SignedIn }

@Composable
fun AuthScreen(
    api: ApiClient,
    isDark: Boolean,
    onToggleTheme: () -> Unit,
    onSignedIn: suspend (user: UserDto, token: String, claimedCount: Int) -> Unit,
) {
    val hk = LocalHisaabColors.current
    val isOnlineState = rememberUpdatedState(LocalIsOnline.current)
    val toast = LocalToastController.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var phase by remember { mutableStateOf(SignInPhase.Ready) }
    val signingIn = phase != SignInPhase.Ready
    var showProgress by remember { mutableStateOf(false) }
    var clientId by remember { mutableStateOf(BuildConfig.GOOGLE_WEB_CLIENT_ID) }
    LaunchedEffect(api, isOnlineState.value) {
        if (isOnlineState.value) {
            runCatching { api.getAuthConfig().googleClientId }.getOrNull()
                ?.takeIf { it.isNotBlank() }?.let { clientId = it }
        }
    }
    LaunchedEffect(signingIn) {
        showProgress = false
        if (signingIn) {
            delay(SignInMotion.ProgressDelayMs)
            showProgress = true
        }
    }

    fun showOfflineSignInToast() {
        toast.show(
            title = "Connect to the internet to sign in",
            body = "Please turn on Wi-Fi or mobile data and try again.",
            kind = ToastKind.ERROR,
        )
    }

    fun isNetworkFailure(throwable: Throwable? = null, message: String? = null): Boolean {
        if (throwable is IOException) return true
        if (throwable is ApiException && (throwable.code == "OFFLINE" || throwable.statusCode == 0)) return true
        val raw = (message ?: throwable?.localizedMessage ?: throwable?.message).orEmpty().lowercase()
        return raw.contains("unable to resolve host") ||
            raw.contains("no address associated") ||
            raw.contains("network") ||
            raw.contains("no internet") ||
            raw.contains("offline") ||
            raw.contains("failed to connect") ||
            raw.contains("timed out") ||
            raw.contains("timeout") ||
            raw.contains("connection interrupted") ||
            raw.contains("7:")
    }

    // Synchronize top hero gradient directly with Theme's darkProgress so top & bottom transition in 100% lockstep
    val heroTop = lerp(Color(0xFF981926), Color(0xFF5A0D16), hk.darkProgress)
    val heroMid = lerp(Color(0xFF6B101A), Color(0xFF3A070E), hk.darkProgress)
    val heroBottom = lerp(Color(0xFF3A060D), Color(0xFF1A0407), hk.darkProgress)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(heroTop, heroMid, heroBottom)
                )
            ),
    ) {
        // Subtle warm antique-brass glow behind the emblem
        Canvas(modifier = Modifier.fillMaxWidth().height(340.dp)) {
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Color(0xFFF6D277).copy(alpha = 0.22f), Color.Transparent),
                    center = Offset(size.width * 0.5f, size.height * 0.52f),
                    radius = size.width * 0.55f,
                ),
                center = Offset(size.width * 0.5f, size.height * 0.52f),
                radius = size.width * 0.55f,
            )
        }

        Column(modifier = Modifier.fillMaxSize()) {
            // Top Brand Showcase Area (Native Android Splash / Welcome Hero)
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 24.dp)
                    .padding(top = 10.dp, bottom = 28.dp),
            ) {
                // Top-right animated Day/Night switcher
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    AnimatedThemeSwitch(
                        isDark = isDark,
                        onToggle = onToggleTheme,
                        onHero = true,
                    )
                }

                Spacer(Modifier.height(14.dp))

                // Official App Emblem Card (Pure white backing so crimson & emerald Nepali text pops!)
                Surface(
                    color = Color.White,
                    shape = RoundedCornerShape(24.dp),
                    shadowElevation = 10.dp,
                    modifier = Modifier
                        .size(88.dp)
                        .border(2.dp, Color(0xFFF6D277).copy(alpha = 0.7f), RoundedCornerShape(24.dp)),
                ) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_hisaab_logo),
                        contentDescription = "Hisaab Kitaab Logo",
                        tint = Color.Unspecified,
                        modifier = Modifier.fillMaxSize().padding(6.dp),
                    )
                }

                Spacer(Modifier.height(14.dp))

                Text(
                    text = "Hisaab Kitaab",
                    color = Color.White,
                    fontFamily = PlusJakartaSansFamily,
                    fontSize = 27.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = (-0.5).sp,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Split outings cleanly. Settle in one go.",
                    color = Color.White.copy(alpha = 0.9f),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    textAlign = TextAlign.Center,
                )
            }

            // Native Bottom Sheet Card (fills remaining screen height cleanly)
            Surface(
                color = hk.card,
                shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp),
                shadowElevation = 12.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .navigationBarsPadding()
                        .padding(horizontal = 24.dp, vertical = 24.dp),
                    verticalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = "Welcome",
                                fontSize = 22.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = hk.inkPrimary,
                            )
                            Text(
                                text = "Sign in with Google to sync your friend groups, live balances, and payment receipts.",
                                fontSize = 13.sp,
                                lineHeight = 19.sp,
                                color = hk.inkSecondary,
                            )
                        }

                        // Native compact feature rows
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            NativeFeatureRow(
                                icon = Icons.Rounded.AccountBalanceWallet,
                                iconBg = hk.crimsonSoft,
                                iconTint = hk.crimsonText,
                                title = "Smart Split & One-Go Settle",
                                subtitle = "Clear your whole group debt with a single transfer.",
                            )
                            NativeFeatureRow(
                                icon = Icons.Rounded.QrCodeScanner,
                                iconBg = hk.brassSoft,
                                iconTint = hk.brassText,
                                title = "Instant Camera QR Join",
                                subtitle = "Scan a friend's QR code or claim your guest balance.",
                            )
                            NativeFeatureRow(
                                icon = Icons.Rounded.VerifiedUser,
                                iconBg = hk.settledSoft,
                                iconTint = hk.settledText,
                                title = "Verified Payment Receipts",
                                subtitle = "Track eSewa, Khalti by IME, Bank & Cash with confirmation.",
                            )
                        }
                    }

                    // Bottom Pinned Action Area
                    Column(
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.padding(top = 14.dp),
                    ) {
                        Button(
                            onClick = {
                                if (signingIn) return@Button
                                if (!isOnlineState.value) {
                                    showOfflineSignInToast()
                                    return@Button
                                }
                                phase = SignInPhase.Choosing
                                scope.launch {
                                    try {
                                        when (val res = GoogleSignInHelper.requestGoogleIdToken(context, clientId)) {
                                            is GoogleSignInResult.Success -> {
                                                phase = SignInPhase.Verifying
                                                val login = api.loginWithGoogle(idToken = res.idToken)
                                                onSignedIn(login.user, login.accessToken, login.claimedGroupsCount)
                                                phase = SignInPhase.SignedIn
                                            }
                                            GoogleSignInResult.Cancelled -> Unit
                                            is GoogleSignInResult.Error -> {
                                                if (!isOnlineState.value || isNetworkFailure(message = res.message)) {
                                                    showOfflineSignInToast()
                                                } else {
                                                    toast.show(
                                                        title = "Sign in failed",
                                                        body = res.message,
                                                        kind = ToastKind.ERROR,
                                                    )
                                                }
                                            }
                                        }
                                    } catch (cancelled: CancellationException) {
                                        throw cancelled
                                    } catch (e: Exception) {
                                        if (!isOnlineState.value || isNetworkFailure(throwable = e)) {
                                            showOfflineSignInToast()
                                        } else {
                                            toast.show(
                                                title = "Sign in failed",
                                                body = e.message ?: "Unable to sign in right now. Please try again.",
                                                kind = ToastKind.ERROR,
                                            )
                                        }
                                    } finally {
                                        if (phase != SignInPhase.SignedIn) phase = SignInPhase.Ready
                                    }
                                }
                            },
                            enabled = !signingIn,
                            shape = RoundedCornerShape(16.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = hk.crimson,
                                contentColor = Color.White,
                                disabledContainerColor = hk.crimson,
                                disabledContentColor = Color.White,
                            ),
                            elevation = ButtonDefaults.buttonElevation(defaultElevation = 3.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(56.dp),
                        ) {
                            Surface(
                                color = Color.White, shape = RoundedCornerShape(9.dp),
                                modifier = Modifier.size(30.dp),
                            ) {
                                Box(contentAlignment = Alignment.Center) { GoogleGMark(Modifier.size(18.dp)) }
                            }
                            Spacer(Modifier.width(12.dp))
                            Crossfade(
                                targetState = if (showProgress) phase else SignInPhase.Ready,
                                modifier = Modifier.weight(1f),
                                animationSpec = tween(SignInMotion.SwapMs, easing = FastOutSlowInEasing),
                                label = "Sign-in status",
                            ) { state ->
                                val label = when (state) {
                                    SignInPhase.Ready -> "Continue with Google"
                                    SignInPhase.Choosing -> "Choose an account"
                                    SignInPhase.Verifying -> "Signing in…"
                                    SignInPhase.SignedIn -> "Signed in"
                                }
                                Text(label, fontWeight = FontWeight.Bold, fontSize = 15.sp,
                                    textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
                            }
                            Spacer(Modifier.width(8.dp))
                            Crossfade(
                                targetState = signingIn && showProgress,
                                animationSpec = tween(SignInMotion.SwapMs), label = "Sign-in progress",
                                modifier = Modifier.size(HisaabSizes.iconButton),
                            ) { busy ->
                                if (busy) CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp)
                                else Icon(Icons.AutoMirrored.Rounded.ArrowForward, contentDescription = null)
                            }
                        }

                        if (!isOnlineState.value) {
                            Text(
                                text = "Offline mode · Reconnect to sign in",
                                fontSize = 11.sp,
                                color = hk.crimsonText,
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun NativeFeatureRow(
    icon: ImageVector,
    iconBg: Color,
    iconTint: Color,
    title: String,
    subtitle: String,
) {
    val hk = LocalHisaabColors.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(hk.cardAlt)
            .border(1.dp, hk.border.copy(alpha = 0.7f), RoundedCornerShape(16.dp))
            .padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(44.dp)
                .clip(CircleShape)
                .background(iconBg),
        ) {
            Icon(icon, contentDescription = null, tint = iconTint, modifier = Modifier.size(HisaabSizes.iconNav))
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = hk.inkPrimary)
            Text(subtitle, fontSize = 12.sp, lineHeight = 16.sp, color = hk.inkSecondary)
        }
    }
}

@Composable
private fun GoogleGMark(modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val stroke = Stroke(width = size.width * 0.21f, cap = StrokeCap.Butt)
        val inset = size.width * 0.14f
        val arcSize = Size(size.width - inset * 2, size.height - inset * 2)
        val topLeft = Offset(inset, inset)

        drawArc(Color(0xFFEA4335), -145f, 100f, false, topLeft, arcSize, style = stroke)
        drawArc(Color(0xFFFBBC05), 145f, 70f, false, topLeft, arcSize, style = stroke)
        drawArc(Color(0xFF34A853), 40f, 105f, false, topLeft, arcSize, style = stroke)
        drawArc(Color(0xFF4285F4), -12f, 55f, false, topLeft, arcSize, style = stroke)
        drawLine(
            color = Color(0xFF4285F4),
            start = Offset(size.width * 0.50f, size.height * 0.50f),
            end = Offset(size.width * 0.90f, size.height * 0.50f),
            strokeWidth = size.width * 0.19f,
            cap = StrokeCap.Butt,
        )
    }
}
