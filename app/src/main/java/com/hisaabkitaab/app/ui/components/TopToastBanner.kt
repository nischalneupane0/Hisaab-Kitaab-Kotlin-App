package com.hisaabkitaab.app.ui.components

import android.view.Gravity
import android.view.WindowManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import com.hisaabkitaab.app.ui.theme.LocalHisaabColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

enum class ToastKind {
    SUCCESS,
    INFO,
    ERROR,
}

@Immutable
data class TopToastMessage(
    val id: Long,
    val title: String,
    val body: String? = null,
    val kind: ToastKind = ToastKind.SUCCESS,
)

@Stable
class TopToastController {
    private var nextId = 1L
    var current by mutableStateOf<TopToastMessage?>(null)
        private set

    fun show(
        title: String,
        body: String? = null,
        kind: ToastKind = ToastKind.SUCCESS,
    ) {
        current = TopToastMessage(
            id = nextId++,
            title = title,
            body = body?.takeIf { it.isNotBlank() },
            kind = kind,
        )
    }

    fun dismiss(id: Long? = null) {
        if (id == null || current?.id == id) {
            current = null
        }
    }
}

val LocalToastController = staticCompositionLocalOf<TopToastController> {
    error("LocalToastController not provided")
}

/**
 * Top-sliding floating notification banner rendered in a non-focusable, non-modal top Dialog window
 * so it ALWAYS appears in front of open popups/dialogs (ExpenseDetail, SettleUp, Invite, AlertDialog)
 * without blocking touches or keyboard focus underneath:
 * - Slides smoothly in from the top of the screen
 * - Auto-dismisses after 3 seconds (pauses while dragging)
 * - Swipe left, right, or upward to the top of the screen to dismiss immediately
 */
@Composable
fun TopToastOverlay(
    controller: TopToastController,
    modifier: Modifier = Modifier,
) {
    val active = controller.current
    var rendered by remember { mutableStateOf<TopToastMessage?>(null) }
    var visible by remember { mutableStateOf(false) }
    var showWindow by remember { mutableStateOf(false) }
    var isDragging by remember { mutableStateOf(false) }

    val offsetX = remember { Animatable(0f) }
    val offsetY = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val dismissThresholdX = with(density) { 74.dp.toPx() }
    val dismissThresholdUpY = with(density) { 36.dp.toPx() }
    val offscreenX = with(density) { 420.dp.toPx() }
    val offscreenUpY = with(density) { -180.dp.toPx() }
    val maxDownPullY = with(density) { 12.dp.toPx() }

    LaunchedEffect(active?.id) {
        if (active != null) {
            rendered = active
            offsetX.snapTo(0f)
            offsetY.snapTo(0f)
            isDragging = false
            showWindow = true
            // Yield 1 frame so the freshly attached top window runs the slide-in transition
            visible = false
            delay(16L)
            visible = true
        } else {
            visible = false
            delay(230L)
            if (controller.current == null) {
                showWindow = false
                rendered = null
            }
        }
    }

    // Auto-dismiss after 3 seconds whenever visible and not actively dragged
    LaunchedEffect(active?.id, isDragging) {
        val id = active?.id ?: return@LaunchedEffect
        if (!isDragging) {
            delay(3000L)
            if (controller.current?.id == id && !isDragging) {
                visible = false
                delay(240L)
                controller.dismiss(id)
            }
        }
    }

    val currentRendered = rendered
    if (!showWindow || currentRendered == null) return

    key(currentRendered.id) {
        Dialog(
            onDismissRequest = {},
            properties = DialogProperties(
                dismissOnBackPress = false,
                dismissOnClickOutside = false,
                usePlatformDefaultWidth = false,
                decorFitsSystemWindows = false,
            ),
        ) {
            val dialogWindow = (LocalView.current.parent as? DialogWindowProvider)?.window
            SideEffect {
                dialogWindow?.let { w ->
                    w.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
                    w.setDimAmount(0f)
                    w.addFlags(
                        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                    )
                    w.setGravity(Gravity.TOP or Gravity.CENTER_HORIZONTAL)
                    w.setLayout(
                        WindowManager.LayoutParams.MATCH_PARENT,
                        WindowManager.LayoutParams.WRAP_CONTENT,
                    )
                    w.setBackgroundDrawableResource(android.R.color.transparent)
                }
            }

            Box(
                modifier = modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                contentAlignment = Alignment.TopCenter,
            ) {
                AnimatedVisibility(
                    visible = visible,
                    enter = slideInVertically(
                        initialOffsetY = { -it - 48 },
                        animationSpec = spring(
                            dampingRatio = 0.78f,
                            stiffness = 380f,
                        ),
                    ) + fadeIn(tween(180)),
                    exit = slideOutVertically(
                        targetOffsetY = { -it - 48 },
                        animationSpec = tween(220, easing = FastOutSlowInEasing),
                    ) + fadeOut(tween(180)),
                ) {
                    val toast = currentRendered
            val hk = LocalHisaabColors.current
            val accentBg = when (toast.kind) {
                ToastKind.SUCCESS -> hk.settledSoft
                ToastKind.INFO -> hk.brassSoft
                ToastKind.ERROR -> hk.crimsonSoft
            }
            val accentTint = when (toast.kind) {
                ToastKind.SUCCESS -> hk.settledText
                ToastKind.INFO -> hk.brassText
                ToastKind.ERROR -> hk.crimsonText
            }
            val borderColor = when (toast.kind) {
                ToastKind.SUCCESS -> hk.settled.copy(alpha = 0.55f)
                ToastKind.INFO -> hk.brass.copy(alpha = 0.6f)
                ToastKind.ERROR -> hk.crimson.copy(alpha = 0.65f)
            }
            val icon = when (toast.kind) {
                ToastKind.SUCCESS -> Icons.Rounded.CheckCircle
                ToastKind.INFO -> Icons.Rounded.NotificationsActive
                ToastKind.ERROR -> Icons.Rounded.ErrorOutline
            }

            val xProgress = abs(offsetX.value) / (offscreenX * 0.72f)
            val yProgress = (-offsetY.value).coerceAtLeast(0f) / (abs(offscreenUpY) * 0.85f)
            val swipeAlpha = (1f - maxOf(xProgress, yProgress)).coerceIn(0.15f, 1f)

            Surface(
                color = hk.card,
                shape = RoundedCornerShape(18.dp),
                shadowElevation = 10.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 460.dp)
                    .offset { IntOffset(offsetX.value.roundToInt(), offsetY.value.roundToInt()) }
                    .graphicsLayer { alpha = swipeAlpha }
                    .border(1.2.dp, borderColor, RoundedCornerShape(18.dp))
                    .pointerInput(toast.id) {
                        var lockedAxis = 0 // 0 = undecided, 1 = horizontal, 2 = vertical
                        detectDragGestures(
                            onDragStart = {
                                isDragging = true
                                lockedAxis = 0
                            },
                            onDragCancel = {
                                isDragging = false
                                lockedAxis = 0
                                scope.launch {
                                    launch {
                                        offsetX.animateTo(
                                            0f,
                                            spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = 420f),
                                        )
                                    }
                                    launch {
                                        offsetY.animateTo(
                                            0f,
                                            spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = 420f),
                                        )
                                    }
                                }
                            },
                            onDragEnd = {
                                val currentX = offsetX.value
                                val currentY = offsetY.value
                                lockedAxis = 0
                                when {
                                    currentY <= -dismissThresholdUpY -> {
                                        scope.launch {
                                            offsetY.animateTo(offscreenUpY, tween(160, easing = FastOutSlowInEasing))
                                            visible = false
                                            isDragging = false
                                            controller.dismiss(toast.id)
                                        }
                                    }
                                    abs(currentX) >= dismissThresholdX -> {
                                        val target = if (currentX > 0f) offscreenX else -offscreenX
                                        scope.launch {
                                            offsetX.animateTo(target, tween(170, easing = FastOutSlowInEasing))
                                            visible = false
                                            isDragging = false
                                            controller.dismiss(toast.id)
                                        }
                                    }
                                    else -> {
                                        isDragging = false
                                        scope.launch {
                                            launch {
                                                offsetX.animateTo(
                                                    0f,
                                                    spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = 420f),
                                                )
                                            }
                                            launch {
                                                offsetY.animateTo(
                                                    0f,
                                                    spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = 420f),
                                                )
                                            }
                                        }
                                    }
                                }
                            },
                            onDrag = { change, dragAmount ->
                                change.consume()
                                if (lockedAxis == 0 && (abs(dragAmount.x) > 2f || abs(dragAmount.y) > 2f)) {
                                    lockedAxis = if (abs(dragAmount.x) >= abs(dragAmount.y)) 1 else 2
                                }
                                scope.launch {
                                    if (lockedAxis == 1) {
                                        offsetX.snapTo(offsetX.value + dragAmount.x)
                                    } else {
                                        val nextY = (offsetY.value + dragAmount.y).coerceAtMost(maxDownPullY)
                                        offsetY.snapTo(nextY)
                                    }
                                }
                            },
                        )
                    },
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 12.dp, end = 6.dp, top = 11.dp, bottom = 11.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(accentBg),
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = accentTint,
                            modifier = Modifier.size(19.dp),
                        )
                    }
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(1.dp),
                    ) {
                        Text(
                            text = toast.title,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = hk.inkPrimary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (!toast.body.isNullOrBlank()) {
                            Text(
                                text = toast.body,
                                fontSize = 12.sp,
                                color = hk.inkSecondary,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    IconButton(
                        onClick = {
                            scope.launch {
                                visible = false
                                delay(200L)
                                controller.dismiss(toast.id)
                            }
                        },
                        modifier = Modifier.size(32.dp),
                    ) {
                        Icon(
                            Icons.Rounded.Close,
                            contentDescription = "Dismiss",
                            tint = hk.inkMuted,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }
        }
        }
        }
    }
}
