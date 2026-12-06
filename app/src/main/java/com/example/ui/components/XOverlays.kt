package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.ChevronLeft
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetState
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.example.domain.util.DateUtils
import com.example.ui.theme.XTheme
import kotlinx.coroutines.delay

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun XSheet(
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    sheetState: SheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    title: String? = null,
    subtitle: String? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val colors = XTheme.colors
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp),
        containerColor = colors.background,
        contentColor = colors.foreground,
        scrimColor = Color.Black.copy(alpha = 0.50f),
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(top = 10.dp, bottom = 6.dp)
                    .width(36.dp)
                    .height(4.dp)
                    .clip(CircleShape)
                    .background(colors.border)
            )
        }
    ) {
        Column(
            modifier = modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = 16.dp)
                .padding(bottom = 16.dp)
        ) {
            if (!title.isNullOrBlank()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = if (subtitle != null) 4.dp else 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.titleMedium,
                            color = colors.foreground
                        )
                        if (!subtitle.isNullOrBlank()) {
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.mutedForeground
                            )
                        }
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(
                            imageVector = Icons.Outlined.Close,
                            contentDescription = "Close",
                            tint = colors.mutedForeground,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
            content()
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
    val shape = RoundedCornerShape(12.dp)
    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(colors.background)
                .border(1.dp, colors.border, shape)
                .padding(20.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = colors.foreground
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = description,
                style = MaterialTheme.typography.bodyMedium,
                color = colors.mutedForeground
            )
            Spacer(Modifier.height(20.dp))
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
            val shape = RoundedCornerShape(10.dp)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .clip(shape)
                    .background(colors.foreground)
                    .border(1.dp, colors.border.copy(alpha = 0.25f), shape)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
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
    val filtered = remember(options, query) {
        if (query.isBlank()) options
        else options.filter { it.label.contains(query.trim(), ignoreCase = true) }
    }

    XSheet(onDismiss = onDismiss, title = title) {
        if (searchable) {
            XInput(
                value = query,
                onValueChange = { query = it },
                placeholder = "Search or type new…",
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
        LazyColumn(
            modifier = Modifier.heightIn(max = 360.dp),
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
                    XSeparator(modifier = Modifier.padding(vertical = 8.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .clickable {
                                onCreate(query.trim())
                                onDismiss()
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
