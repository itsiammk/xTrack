package com.example.ui.components

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.graphics.Rect
import android.view.View
import android.view.ViewTreeObserver
import android.view.Window
import android.view.WindowManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.ChevronLeft
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Keyboard
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SheetState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TimeInput
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TimePickerDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import com.example.domain.util.DateUtils
import com.example.ui.theme.XTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

val LocalHostImeBottomPx = compositionLocalOf { 0 }
val LocalHostNavBarBottomPx = compositionLocalOf { 0 }

private fun View.findDialogWindow(): Window? {
    var current: Any? = this
    while (current != null) {
        if (current is DialogWindowProvider) return current.window
        current = if (current is View) current.parent else null
    }
    return null
}

private fun Context.findActivity(): Activity? {
    var ctx: Context? = this
    while (ctx is ContextWrapper) {
        if (ctx is Activity) return ctx
        ctx = ctx.baseContext
    }
    return null
}

/**
 * Returns the bottom obstruction (keyboard or navigation bar) that must be padded inside
 * [currentView] so content always sits cleanly above the soft keyboard on API 24-36+, even
 * inside separate Compose Dialog windows where `WindowInsets.ime` can report 0.
 *
 * Subtracts any space already cleared below [currentView] on screen so the layout never
 * double-pads when the OS physically resizes the window (`adjustResize`).
 */
@Composable
internal fun rememberEffectiveOverlayBottomInsets(): Pair<Int, Boolean> {
    val view = LocalView.current
    val context = LocalContext.current
    val density = LocalDensity.current
    val dialogWindow = remember(view) { view.findDialogWindow() }
    val dialogDecor = dialogWindow?.decorView ?: view
    val hostDecor = remember(context) { context.findActivity()?.window?.decorView }

    val composeImePx = WindowInsets.ime.getBottom(density)
    val composeNavPx = WindowInsets.navigationBars.getBottom(density)
    val hostComposeImePx = LocalHostImeBottomPx.current
    val hostComposeNavPx = LocalHostNavBarBottomPx.current

    var alreadyClearedBottomPx by remember { mutableIntStateOf(0) }
    var rootImePx by remember { mutableIntStateOf(0) }
    var rootNavPx by remember { mutableIntStateOf(0) }
    var visibleFrameObstructionPx by remember { mutableIntStateOf(0) }

    DisposableEffect(view, dialogDecor, hostDecor) {
        val updateMeasurements = {
            val rootForBounds = hostDecor?.takeIf { it.height > 0 } ?: dialogDecor.rootView
            val rootHeight = rootForBounds?.height ?: 0
            val rootLoc = IntArray(2)
            rootForBounds?.getLocationOnScreen(rootLoc)
            val rootBottomOnScreen = rootLoc[1] + rootHeight

            val viewLoc = IntArray(2)
            view.getLocationOnScreen(viewLoc)
            val viewBottomOnScreen = if (view.height > 0) viewLoc[1] + view.height else rootBottomOnScreen
            val cleared = if (rootHeight > 0 && view.height > 0) {
                (rootBottomOnScreen - viewBottomOnScreen).coerceAtLeast(0)
            } else 0

            val dRootIme = ViewCompat.getRootWindowInsets(dialogDecor)
                ?.getInsets(WindowInsetsCompat.Type.ime())?.bottom ?: 0
            val hRootIme = hostDecor?.let {
                ViewCompat.getRootWindowInsets(it)?.getInsets(WindowInsetsCompat.Type.ime())?.bottom
            } ?: 0
            val dRootNav = ViewCompat.getRootWindowInsets(dialogDecor)
                ?.getInsets(WindowInsetsCompat.Type.navigationBars())?.bottom ?: 0
            val hRootNav = hostDecor?.let {
                ViewCompat.getRootWindowInsets(it)?.getInsets(WindowInsetsCompat.Type.navigationBars())?.bottom
            } ?: 0

            val visObstruction = if (rootHeight > 0) {
                var minVisibleBottom = rootBottomOnScreen
                val dRect = Rect()
                dialogDecor.getWindowVisibleDisplayFrame(dRect)
                if (dRect.height() > 0 && dRect.bottom in 1 until minVisibleBottom) {
                    minVisibleBottom = dRect.bottom
                }
                if (hostDecor != null && hostDecor !== dialogDecor) {
                    val hRect = Rect()
                    hostDecor.getWindowVisibleDisplayFrame(hRect)
                    if (hRect.height() > 0 && hRect.bottom in 1 until minVisibleBottom) {
                        minVisibleBottom = hRect.bottom
                    }
                }
                (rootBottomOnScreen - minVisibleBottom).coerceAtLeast(0)
            } else 0

            val newRootIme = max(dRootIme, hRootIme)
            val newRootNav = max(dRootNav, hRootNav)
            if (cleared != alreadyClearedBottomPx) alreadyClearedBottomPx = cleared
            if (newRootIme != rootImePx) rootImePx = newRootIme
            if (newRootNav != rootNavPx) rootNavPx = newRootNav
            if (visObstruction != visibleFrameObstructionPx) visibleFrameObstructionPx = visObstruction
        }

        // Initial measurement once attached
        updateMeasurements()

        val listener = ViewTreeObserver.OnGlobalLayoutListener { updateMeasurements() }
        val layoutChangeListener = View.OnLayoutChangeListener { _, _, _, _, bottom, _, _, _, oldBottom ->
            if (bottom != oldBottom) updateMeasurements()
        }
        val dialogVto = dialogDecor.viewTreeObserver
        if (dialogVto.isAlive) dialogVto.addOnGlobalLayoutListener(listener)
        dialogDecor.addOnLayoutChangeListener(layoutChangeListener)

        val hostVto = if (hostDecor != null && hostDecor !== dialogDecor) hostDecor.viewTreeObserver else null
        if (hostVto?.isAlive == true) hostVto.addOnGlobalLayoutListener(listener)
        if (hostDecor != null && hostDecor !== dialogDecor) {
            hostDecor.addOnLayoutChangeListener(layoutChangeListener)
        }

        onDispose {
            if (dialogDecor.viewTreeObserver.isAlive) {
                dialogDecor.viewTreeObserver.removeOnGlobalLayoutListener(listener)
            }
            dialogDecor.removeOnLayoutChangeListener(layoutChangeListener)
            if (hostDecor != null && hostDecor !== dialogDecor) {
                if (hostDecor.viewTreeObserver.isAlive) {
                    hostDecor.viewTreeObserver.removeOnGlobalLayoutListener(listener)
                }
                hostDecor.removeOnLayoutChangeListener(layoutChangeListener)
            }
        }
    }

    val navBarPx = max(max(composeNavPx, hostComposeNavPx), rootNavPx)
    val liveImePx = max(max(composeImePx, hostComposeImePx), rootImePx)

    val imeThresholdPx = navBarPx + with(density) { 48.dp.roundToPx() }
    val rawImePx = if (liveImePx > 0) {
        liveImePx
    } else if (visibleFrameObstructionPx > imeThresholdPx) {
        visibleFrameObstructionPx
    } else {
        0
    }

    val isImeOpen = rawImePx > 0
    val requiredTotalFromScreenBottom = max(navBarPx, rawImePx)
    val missingBottomPaddingPx = (requiredTotalFromScreenBottom - alreadyClearedBottomPx).coerceAtLeast(0)
    return missingBottomPaddingPx to isImeOpen
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun XSheet(
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    @Suppress("UNUSED_PARAMETER")
    sheetState: SheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    title: String? = null,
    subtitle: String? = null,
    scrollable: Boolean = false,
    content: @Composable ColumnScope.() -> Unit
) {
    val colors = XTheme.colors
    val dimens = XTheme.dimens
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val dismissThresholdPx = with(density) { 110.dp.toPx() }
    val offscreenPx = with(density) { 420.dp.toPx() }
    val dragOffsetY = remember { Animatable(0f) }
    var visible by remember { mutableStateOf(false) }
    var isClosing by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { visible = true }

    val requestDismiss: () -> Unit = {
        if (!isClosing) {
            isClosing = true
            scope.launch {
                visible = false
                dragOffsetY.animateTo(
                    targetValue = offscreenPx,
                    animationSpec = tween(durationMillis = 190)
                )
                onDismiss()
            }
        }
    }

    Dialog(
        onDismissRequest = requestDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        val dialogView = LocalView.current
        val dialogWindow = remember(dialogView) { dialogView.findDialogWindow() }
        SideEffect {
            dialogWindow?.let { win ->
                win.setLayout(
                    WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.MATCH_PARENT
                )
                WindowCompat.setDecorFitsSystemWindows(win, false)
                @Suppress("DEPRECATION")
                win.setSoftInputMode(
                    WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE or
                        WindowManager.LayoutParams.SOFT_INPUT_STATE_UNCHANGED
                )
                win.clearFlags(WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM)
                win.clearFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE)
            }
        }
        val (bottomInsetPx, isImeOpen) = rememberEffectiveOverlayBottomInsets()
        val bottomInsetDp = with(density) { bottomInsetPx.toDp() }
        val outerTopPad = if (isImeOpen) 6.dp else dimens.itemSpacing
        val outerBottomPad = bottomInsetDp + if (isImeOpen) 6.dp else dimens.itemSpacing
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = if (visible) 0.54f else 0.0f))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = requestDismiss
                    )
            )
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .padding(
                        start = dimens.itemSpacing,
                        end = dimens.itemSpacing,
                        top = outerTopPad,
                        bottom = outerBottomPad
                    )
            ) {
                val isWide = maxWidth >= 600.dp
            val shape = if (isWide) RoundedCornerShape(dimens.cardRadius + 8.dp)
            else RoundedCornerShape(
                topStart = dimens.cardRadius + 10.dp,
                topEnd = dimens.cardRadius + 10.dp,
                bottomStart = dimens.cardRadius + 4.dp,
                bottomEnd = dimens.cardRadius + 4.dp
            )

            AnimatedVisibility(
                visible = visible,
                enter = fadeIn(tween(180)) + slideInVertically(
                    animationSpec = spring(dampingRatio = 0.86f, stiffness = 420f),
                    initialOffsetY = { it / 4 }
                ),
                exit = fadeOut(tween(170)) + slideOutVertically(
                    animationSpec = tween(190),
                    targetOffsetY = { it / 3 }
                ),
                modifier = Modifier.align(if (isWide) Alignment.Center else Alignment.BottomCenter)
            ) {
                Surface(
                    modifier = modifier
                        .fillMaxWidth()
                        .widthIn(max = 560.dp)
                        .heightIn(max = maxHeight)
                        .offset { IntOffset(0, dragOffsetY.value.roundToInt()) }
                        .draggable(
                            orientation = Orientation.Vertical,
                            state = rememberDraggableState { delta ->
                                if (!isClosing) {
                                    val next = (dragOffsetY.value + delta).coerceAtLeast(0f)
                                    scope.launch { dragOffsetY.snapTo(next) }
                                }
                            },
                            onDragStopped = { velocity ->
                                if (dragOffsetY.value > dismissThresholdPx || velocity > 900f) {
                                    requestDismiss()
                                } else {
                                    scope.launch {
                                        dragOffsetY.animateTo(0f, spring(dampingRatio = 0.78f, stiffness = 450f))
                                    }
                                }
                            }
                        )
                        .pointerInput(Unit) {
                            detectTapGestures { }
                        },
                    shape = shape,
                    color = colors.sheetBackground,
                    contentColor = colors.foreground,
                    tonalElevation = 4.dp,
                    shadowElevation = 12.dp
                ) {
                    val sheenMod = if (colors.isGlass) {
                        Modifier.drawWithContent {
                            drawRect(
                                brush = Brush.verticalGradient(
                                    colors = listOf(Color(0x26FFFFFF), Color.Transparent),
                                    startY = 0f,
                                    endY = size.height * 0.25f
                                )
                            )
                            drawContent()
                        }
                    } else Modifier

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(sheenMod)
                            .then(
                                if (colors.cardBorderBrush != null) Modifier.border(1.dp, colors.cardBorderBrush, shape)
                                else Modifier.border(1.dp, colors.border, shape)
                            )
                            .padding(
                                start = dimens.sheetHorizontalPad,
                                end = dimens.sheetHorizontalPad,
                                top = if (isImeOpen) (dimens.screenTopPad * 0.65f).coerceAtLeast(8.dp) else dimens.screenTopPad,
                                bottom = if (isImeOpen) (dimens.sheetBottomPad * 0.6f).coerceAtLeast(10.dp) else dimens.sheetBottomPad
                            )
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 6.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(36.dp)
                                    .height(4.dp)
                                    .clip(CircleShape)
                                    .background(colors.mutedForeground.copy(alpha = 0.35f))
                            )
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = if (!subtitle.isNullOrBlank()) 8.dp else 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                if (!title.isNullOrBlank()) {
                                    Text(
                                        text = title,
                                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                        color = colors.foreground
                                    )
                                }
                                if (!subtitle.isNullOrBlank()) {
                                    Spacer(Modifier.height(2.dp))
                                    Text(
                                        text = subtitle,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = colors.mutedForeground
                                    )
                                }
                            }
                            IconButton(
                                onClick = requestDismiss,
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("popup_close_button")
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(34.dp)
                                        .clip(CircleShape)
                                        .background(colors.muted)
                                        .border(1.dp, colors.border, CircleShape),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Close,
                                        contentDescription = "Close popup",
                                        tint = colors.foreground,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                        if (scrollable) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f, fill = false)
                                    .verticalScroll(rememberScrollState()),
                                content = content
                            )
                        } else {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f, fill = false),
                                content = content
                            )
                        }
                    }
                }
            }
            }
        }
    }
}

@Composable
fun XDialog(
    title: String,
    description: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    dismissLabel: String = "Cancel",
    destructive: Boolean = false
) {
    val colors = XTheme.colors
    val shape = RoundedCornerShape(18.dp)
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { visible = true }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        val dialogView = LocalView.current
        val dialogWindow = remember(dialogView) { dialogView.findDialogWindow() }
        val density = LocalDensity.current
        SideEffect {
            dialogWindow?.let { win ->
                win.setLayout(
                    WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.MATCH_PARENT
                )
                WindowCompat.setDecorFitsSystemWindows(win, false)
                @Suppress("DEPRECATION")
                win.setSoftInputMode(
                    WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE or
                        WindowManager.LayoutParams.SOFT_INPUT_STATE_UNCHANGED
                )
                win.clearFlags(WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM)
                win.clearFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE)
            }
        }
        val (bottomInsetPx, isImeOpen) = rememberEffectiveOverlayBottomInsets()
        val bottomInsetDp = with(density) { bottomInsetPx.toDp() }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.54f)),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onDismiss
                    )
            )
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .padding(
                        start = 16.dp,
                        end = 16.dp,
                        top = if (isImeOpen) 8.dp else 14.dp,
                        bottom = bottomInsetDp + if (isImeOpen) 8.dp else 14.dp
                    ),
                contentAlignment = Alignment.Center
            ) {
            AnimatedVisibility(
                visible = visible,
                enter = fadeIn(tween(170)) + scaleIn(initialScale = 0.94f, animationSpec = tween(180)),
                exit = fadeOut(tween(130)) + scaleOut(targetScale = 0.94f)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 460.dp)
                        .heightIn(max = maxHeight)
                        .clip(shape)
                        .background(colors.sheetBackground)
                        .then(
                            if (colors.cardBorderBrush != null) Modifier.border(1.dp, colors.cardBorderBrush, shape)
                            else Modifier.border(1.dp, colors.border, shape)
                        )
                        .pointerInput(Unit) {
                            detectTapGestures { }
                        }
                        .verticalScroll(rememberScrollState())
                        .padding(18.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = colors.foreground,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("dialog_close_button")
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .background(colors.muted)
                                    .border(1.dp, colors.border, CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Close,
                                    contentDescription = "Close dialog",
                                    tint = colors.foreground,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = description,
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.mutedForeground
                    )
                    Spacer(Modifier.height(18.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)
                    ) {
                        XButton(
                            onClick = onDismiss,
                            variant = XButtonVariant.Outline,
                            size = XButtonSize.Sm
                        ) {
                            Text(dismissLabel)
                        }
                        XButton(
                            onClick = onConfirm,
                            variant = if (destructive) XButtonVariant.Destructive else XButtonVariant.Default,
                            size = XButtonSize.Sm
                        ) {
                            Text(confirmLabel)
                        }
                    }
                }
            }
            }
        }
    }
}

data class XToastMessage(
    val id: Long = System.nanoTime(),
    val message: String,
    val actionLabel: String? = null,
    val durationMs: Long = 4000L,
    val onAction: (() -> Unit)? = null
)

@Stable
class XToastState {
    var current by mutableStateOf<XToastMessage?>(null)
        private set

    fun show(
        message: String,
        actionLabel: String? = null,
        durationMs: Long = 4000L,
        onAction: (() -> Unit)? = null
    ) {
        current = XToastMessage(
            message = message,
            actionLabel = actionLabel,
            durationMs = durationMs,
            onAction = onAction
        )
    }

    fun dismiss() {
        current = null
    }
}

@Composable
fun XToastHost(
    toastState: XToastState,
    modifier: Modifier = Modifier
) {
    val colors = XTheme.colors
    val haptics = rememberXHaptics()
    val msg = toastState.current

    LaunchedEffect(msg?.id) {
        if (msg != null) {
            delay(msg.durationMs)
            if (toastState.current?.id == msg.id) {
                toastState.dismiss()
            }
        }
    }

    AnimatedVisibility(
        visible = msg != null,
        enter = fadeIn(tween(180)) + slideInVertically(
            spring(dampingRatio = 0.82f, stiffness = 460f)
        ) { it / 2 },
        exit = fadeOut(tween(150)) + slideOutVertically(tween(160)) { it / 2 },
        modifier = modifier
    ) {
        if (msg != null) {
            val shape = CircleShape
            val scope = rememberCoroutineScope()
            val swipeX = remember(msg.id) { Animatable(0f) }
            val progress = remember(msg.id) { Animatable(1f) }
            LaunchedEffect(msg.id) {
                progress.snapTo(1f)
                progress.animateTo(0f, tween(durationMillis = msg.durationMs.toInt()))
            }
            val dismissDistPx = with(LocalDensity.current) { 90.dp.toPx() }
            val pillSurface = if (colors.isDark) {
                colors.sheetBackground.copy(alpha = 0.92f)
            } else {
                colors.foreground.copy(alpha = 0.94f)
            }
            val pillContent = if (colors.isDark) colors.foreground else colors.background
            val pillBorder = if (colors.isDark) {
                colors.cardBorderBrush ?: Brush.linearGradient(
                    listOf(Color.White.copy(alpha = 0.22f), Color.White.copy(alpha = 0.06f))
                )
            } else {
                Brush.linearGradient(
                    listOf(colors.border.copy(alpha = 0.35f), colors.border.copy(alpha = 0.12f))
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .offset { IntOffset(swipeX.value.roundToInt(), 0) }
                    .alpha((1f - abs(swipeX.value) / (dismissDistPx * 2f)).coerceIn(0.25f, 1f))
                    .draggable(
                        orientation = Orientation.Horizontal,
                        state = rememberDraggableState { delta ->
                            scope.launch { swipeX.snapTo(swipeX.value + delta) }
                        },
                        onDragStopped = { velocity ->
                            if (abs(swipeX.value) > dismissDistPx || abs(velocity) > 700f) {
                                toastState.dismiss()
                            } else {
                                scope.launch { swipeX.animateTo(0f, spring()) }
                            }
                        }
                    )
                    .clip(shape)
                    .background(pillSurface)
                    .border(1.dp, pillBorder, shape)
            ) {
                // Countdown hairline sweep at bottom edge of the floating glass pill.
                Box(
                    modifier = Modifier
                        .fillMaxWidth(progress.value.coerceIn(0f, 1f))
                        .height(2.dp)
                        .align(Alignment.BottomStart)
                        .background(
                            if (msg.actionLabel != null) colors.primary else colors.success.copy(alpha = 0.8f)
                        )
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = msg.message,
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                        color = pillContent,
                        maxLines = 2,
                        modifier = Modifier.weight(1f).padding(vertical = 6.dp)
                    )
                    if (msg.actionLabel != null && msg.onAction != null) {
                        Box(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(CircleShape)
                                .clickable {
                                    haptics.confirm()
                                    val act = msg.onAction
                                    toastState.dismiss()
                                    act()
                                }
                                .padding(horizontal = 4.dp, vertical = 4.dp)
                                .testTag("toast_action_button"),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = msg.actionLabel,
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = colors.primaryForeground,
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(colors.primary)
                                    .padding(horizontal = 12.dp, vertical = 6.dp)
                            )
                        }
                    }
                    IconButton(
                        onClick = { toastState.dismiss() },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("toast_close_button")
                    ) {
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clip(CircleShape)
                                .background(pillContent.copy(alpha = 0.14f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Close,
                                contentDescription = "Close notification",
                                tint = pillContent,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

data class SelectOption<T>(
    val value: T,
    val label: String,
    val subtitle: String? = null,
    val iconKey: String? = null
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun <T> XSelectSheet(
    title: String,
    options: List<SelectOption<T>>,
    selectedValue: T?,
    onSelect: (T) -> Unit,
    onDismiss: () -> Unit,
    searchable: Boolean = false,
    createLabel: String? = null,
    onCreate: ((String) -> Unit)? = null
) {
    val colors = XTheme.colors
    var query by remember { mutableStateOf("") }
    var inlineCreateName by remember { mutableStateOf("") }
    var showInlineCreate by remember { mutableStateOf(options.isEmpty() && createLabel != null && onCreate != null) }
    val filtered = remember(options, query) {
        if (query.isBlank()) options
        else options.filter {
            it.label.contains(query.trim(), ignoreCase = true) ||
                (it.subtitle?.contains(query.trim(), ignoreCase = true) == true)
        }
    }

    XSheet(onDismiss = onDismiss, title = title) {
        if (searchable && !showInlineCreate) {
            XInput(
                value = query,
                onValueChange = { query = it },
                placeholder = if (createLabel != null) "Search or type a new name…" else "Search…",
                leadingContent = {
                    Icon(
                        imageVector = Icons.Outlined.Search,
                        contentDescription = null,
                        tint = colors.mutedForeground,
                        modifier = Modifier.size(18.dp)
                    )
                },
                modifier = Modifier.padding(bottom = 12.dp)
            )
        }

        if (showInlineCreate && createLabel != null && onCreate != null) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                XInput(
                    value = inlineCreateName,
                    onValueChange = { inlineCreateName = it },
                    label = createLabel,
                    placeholder = "Enter name…"
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (options.isNotEmpty()) {
                        XButton(
                            onClick = { showInlineCreate = false },
                            variant = XButtonVariant.Outline,
                            modifier = Modifier.weight(1f)
                        ) { Text("Back") }
                    }
                    XButton(
                        onClick = {
                            val clean = inlineCreateName.trim()
                            if (clean.isNotEmpty()) {
                                onCreate(clean)
                                onDismiss()
                            }
                        },
                        enabled = inlineCreateName.isNotBlank(),
                        modifier = Modifier.weight(1.3f)
                    ) { Text(createLabel) }
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .heightIn(max = 320.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                items(filtered) { opt ->
                    val isSelected = opt.value == selectedValue
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (isSelected) colors.muted else Color.Transparent)
                            .clickable {
                                onSelect(opt.value)
                                onDismiss()
                            }
                            .padding(horizontal = 12.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        if (opt.iconKey != null) {
                            Icon(
                                imageVector = CategoryIcons.iconFor(opt.iconKey),
                                contentDescription = null,
                                tint = colors.foreground,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = opt.label,
                                style = MaterialTheme.typography.bodyLarge.copy(
                                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal
                                ),
                                color = colors.foreground
                            )
                            if (!opt.subtitle.isNullOrBlank()) {
                                Text(
                                    text = opt.subtitle,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.mutedForeground
                                )
                            }
                        }
                        if (isSelected) {
                            Icon(
                                imageVector = Icons.Outlined.Check,
                                contentDescription = "Selected",
                                tint = colors.foreground,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
                if (createLabel != null && onCreate != null) {
                    item {
                        if (filtered.isNotEmpty()) {
                            XSeparator(modifier = Modifier.padding(vertical = 8.dp))
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(colors.muted.copy(alpha = 0.6f))
                                .clickable {
                                    val clean = query.trim()
                                    if (clean.isNotEmpty()) {
                                        onCreate(clean)
                                        onDismiss()
                                    } else {
                                        showInlineCreate = true
                                    }
                                }
                                .padding(horizontal = 12.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Add,
                                contentDescription = null,
                                tint = colors.foreground,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = if (query.isNotBlank()) "$createLabel \"${query.trim()}\"" else createLabel,
                                style = MaterialTheme.typography.labelLarge,
                                color = colors.foreground
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun XDatePickerSheet(
    title: String = "Select date",
    initialEpochDay: Long = DateUtils.todayEpochDay(),
    onSelect: (Long) -> Unit,
    onDismiss: () -> Unit
) {
    val colors = XTheme.colors
    val today = remember { DateUtils.todayEpochDay() }
    var viewingMonthStart by remember { mutableLongStateOf(DateUtils.startOfMonth(initialEpochDay)) }
    val (year, month, _) = DateUtils.epochDayToYmd(viewingMonthStart)
    val daysInMonth = DateUtils.daysInMonth(year, month)
    val firstDowOffset = DateUtils.dayOfWeek(viewingMonthStart) - 1 // 0=Mon..6=Sun

    XSheet(onDismiss = onDismiss, title = title, scrollable = true) {
        // Quick picks
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            XChip("Yesterday", onClick = { onSelect(today - 1); onDismiss() }, selected = initialEpochDay == today - 1)
            XChip("Today", onClick = { onSelect(today); onDismiss() }, selected = initialEpochDay == today)
            XChip("Tomorrow", onClick = { onSelect(today + 1); onDismiss() }, selected = initialEpochDay == today + 1)
        }
        // Month navigation
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            IconButton(onClick = { viewingMonthStart = DateUtils.startOfMonth(DateUtils.addMonths(viewingMonthStart, -1)) }) {
                Icon(Icons.Outlined.ChevronLeft, contentDescription = "Previous month", tint = colors.foreground)
            }
            Text(
                text = DateUtils.formatMonthYear(viewingMonthStart),
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = colors.foreground
            )
            IconButton(onClick = { viewingMonthStart = DateUtils.startOfMonth(DateUtils.addMonths(viewingMonthStart, 1)) }) {
                Icon(Icons.Outlined.ChevronRight, contentDescription = "Next month", tint = colors.foreground)
            }
        }
        // Weekday header
        val weekdays = listOf("M", "T", "W", "T", "F", "S", "S")
        Row(modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp)) {
            weekdays.forEach { wd ->
                Text(
                    text = wd,
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.mutedForeground,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f)
                )
            }
        }
        // Calendar grid
        val totalCells = ((firstDowOffset + daysInMonth + 6) / 7) * 7
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            for (rowStart in 0 until totalCells step 7) {
                Row(modifier = Modifier.fillMaxWidth()) {
                    for (col in 0 until 7) {
                        val cellIndex = rowStart + col
                        val dayNum = cellIndex - firstDowOffset + 1
                        if (dayNum in 1..daysInMonth) {
                            val cellEpoch = DateUtils.ymdToEpochDay(year, month, dayNum)
                            val isSelected = cellEpoch == initialEpochDay
                            val isToday = cellEpoch == today
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .minimumInteractiveComponentSize()
                                    .height(48.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(if (isSelected) colors.primary else Color.Transparent)
                                    .then(
                                        if (isToday && !isSelected) Modifier.border(1.dp, colors.ring, RoundedCornerShape(8.dp))
                                        else Modifier
                                    )
                                    .clickable {
                                        onSelect(cellEpoch)
                                        onDismiss()
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = dayNum.toString(),
                                    style = MaterialTheme.typography.bodyMedium.copy(
                                        fontWeight = if (isSelected || isToday) FontWeight.SemiBold else FontWeight.Normal
                                    ),
                                    color = if (isSelected) colors.primaryForeground else colors.foreground
                                )
                            }
                        } else {
                            Spacer(modifier = Modifier.weight(1f).height(48.dp))
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun XTimePickerSheet(
    title: String = "Select time",
    initialTime24h: String = "09:00",
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit,
    onClear: (() -> Unit)? = null
) {
    val colors = XTheme.colors
    val normalized = remember(initialTime24h) { DateUtils.normalizeTimeTo24h(initialTime24h) ?: "09:00" }
    val initParts = remember(normalized) { normalized.split(":") }
    val initHour = initParts.getOrNull(0)?.toIntOrNull()?.coerceIn(0, 23) ?: 9
    val initMinute = initParts.getOrNull(1)?.toIntOrNull()?.coerceIn(0, 59) ?: 0

    var useKeyboardInput by remember { mutableStateOf(false) }
    val pickerState = rememberTimePickerState(
        initialHour = initHour,
        initialMinute = initMinute,
        is24Hour = false
    )

    val presets = listOf(
        "00:00" to "12:00 AM",
        "09:00" to "9:00 AM",
        "12:00" to "12:00 PM",
        "18:00" to "6:00 PM",
        "21:00" to "9:00 PM"
    )

    XSheet(onDismiss = onDismiss, title = title) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Quick presets (including 12:00 AM for midnight birthday wishes)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(bottom = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                presets.forEach { (time24, label) ->
                    val currentSelected = String.format(
                        java.util.Locale.US,
                        "%02d:%02d",
                        pickerState.hour,
                        pickerState.minute
                    ) == time24
                    XChip(
                        label = label,
                        selected = currentSelected,
                        onClick = {
                            onSelect(time24)
                            onDismiss()
                        }
                    )
                }
            }

            val timePickerColors = TimePickerDefaults.colors(
                clockDialColor = colors.muted,
                clockDialSelectedContentColor = colors.primaryForeground,
                clockDialUnselectedContentColor = colors.foreground,
                selectorColor = colors.primary,
                containerColor = colors.card,
                periodSelectorBorderColor = colors.border,
                periodSelectorSelectedContainerColor = colors.primary,
                periodSelectorSelectedContentColor = colors.primaryForeground,
                periodSelectorUnselectedContainerColor = colors.muted,
                periodSelectorUnselectedContentColor = colors.foreground,
                timeSelectorSelectedContainerColor = colors.primary,
                timeSelectorSelectedContentColor = colors.primaryForeground,
                timeSelectorUnselectedContainerColor = colors.muted,
                timeSelectorUnselectedContentColor = colors.foreground
            )

            if (useKeyboardInput) {
                TimeInput(
                    state = pickerState,
                    colors = timePickerColors
                )
            } else {
                TimePicker(
                    state = pickerState,
                    colors = timePickerColors
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                IconButton(onClick = { useKeyboardInput = !useKeyboardInput }) {
                    Icon(
                        imageVector = if (useKeyboardInput) Icons.Outlined.Schedule else Icons.Outlined.Keyboard,
                        contentDescription = if (useKeyboardInput) "Switch to clock dial" else "Switch to keyboard input",
                        tint = colors.mutedForeground
                    )
                }
                if (onClear != null) {
                    XButton(
                        onClick = {
                            onClear()
                            onDismiss()
                        },
                        variant = XButtonVariant.Outline,
                        modifier = Modifier.weight(1f)
                    ) { Text("Clear") }
                }
                XButton(
                    onClick = {
                        val formatted = String.format(
                            java.util.Locale.US,
                            "%02d:%02d",
                            pickerState.hour,
                            pickerState.minute
                        )
                        onSelect(formatted)
                        onDismiss()
                    },
                    modifier = Modifier.weight(1.3f)
                ) { Text("Save time") }
            }
        }
    }
}
