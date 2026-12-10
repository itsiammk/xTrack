package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.domain.util.DateUtils
import com.example.ui.theme.XTheme
import kotlinx.coroutines.delay

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun XSheet(
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    @Suppress("UNUSED_PARAMETER")
    sheetState: SheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    title: String? = null,
    subtitle: String? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val colors = XTheme.colors
    val shape = RoundedCornerShape(16.dp)
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.52f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss
                )
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            contentAlignment = Alignment.TopCenter
        ) {
            Surface(
                modifier = modifier
                    .fillMaxWidth()
                    .widthIn(max = 560.dp)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {}
                    ),
                shape = shape,
                color = colors.sheetBackground,
                contentColor = colors.foreground,
                tonalElevation = 4.dp,
                shadowElevation = 10.dp
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(
                            if (colors.cardBorderBrush != null) Modifier.border(1.dp, colors.cardBorderBrush, shape)
                            else Modifier.border(1.dp, colors.border, shape)
                        )
                        .padding(horizontal = 16.dp, vertical = 14.dp)
                ) {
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
                            onClick = onDismiss,
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(colors.muted)
                                .border(1.dp, colors.border, CircleShape)
                                .testTag("popup_close_button")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Close,
                                contentDescription = "Close popup",
                                tint = colors.foreground,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                    content()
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
    val shape = RoundedCornerShape(16.dp)
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.52f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss
                )
                .statusBarsPadding()
                .imePadding()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 460.dp)
                    .clip(shape)
                    .background(colors.sheetBackground)
                    .then(
                        if (colors.cardBorderBrush != null) Modifier.border(1.dp, colors.cardBorderBrush, shape)
                        else Modifier.border(1.dp, colors.border, shape)
                    )
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {}
                    )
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
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(colors.muted)
                            .border(1.dp, colors.border, CircleShape)
                            .testTag("dialog_close_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Close,
                            contentDescription = "Close dialog",
                            tint = colors.foreground,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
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
        durationMs: Long = if (actionLabel != null) 8000L else 4000L,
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
        enter = fadeIn() + slideInVertically { it / 2 },
        exit = fadeOut() + slideOutVertically { it / 2 },
        modifier = modifier
    ) {
        if (msg != null) {
            val shape = RoundedCornerShape(12.dp)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .clip(shape)
                    .background(colors.foreground)
                    .border(1.dp, colors.border.copy(alpha = 0.28f), shape)
                    .padding(start = 14.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = msg.message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.background,
                    modifier = Modifier.weight(1f)
                )
                if (msg.actionLabel != null && msg.onAction != null) {
                    Text(
                        text = msg.actionLabel,
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = colors.background,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(colors.background.copy(alpha = 0.16f))
                            .clickable {
                                val act = msg.onAction
                                toastState.dismiss()
                                act()
                            }
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                            .testTag("toast_action_button")
                    )
                }
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(colors.background.copy(alpha = 0.14f))
                        .clickable { toastState.dismiss() }
                        .testTag("toast_close_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = "Close notification",
                        tint = colors.background,
                        modifier = Modifier.size(16.dp)
                    )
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
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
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
                modifier = Modifier.heightIn(max = 320.dp),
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

    XSheet(onDismiss = onDismiss, title = title) {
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
                                    .height(40.dp)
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
                            Spacer(modifier = Modifier.weight(1f).height(40.dp))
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
