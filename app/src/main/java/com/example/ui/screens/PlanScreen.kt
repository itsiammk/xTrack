package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AddShoppingCart
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.CheckBox
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.HourglassBottom
import androidx.compose.material.icons.outlined.LocalOffer
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.Repeat
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.ai.RuleParser
import com.example.data.local.BuyDueType
import com.example.data.local.BuyItemEntity
import com.example.data.local.ReminderEntity
import com.example.data.local.ReminderRepeat
import com.example.data.local.TodoEntity
import com.example.domain.SmartInsightsEngine
import com.example.domain.util.DateUtils
import com.example.domain.util.MoneyUtils
import com.example.ui.AddSheetRequest
import com.example.ui.XTrackUiState
import com.example.ui.components.XBadge
import com.example.ui.components.XBadgeVariant
import com.example.ui.components.XButton
import com.example.ui.components.XButtonSize
import com.example.ui.components.XCard
import com.example.ui.components.XCheckbox
import com.example.ui.components.XEmptyState
import com.example.ui.components.XInput
import com.example.ui.components.XSegmentedControl
import com.example.ui.components.privacyMaskedMoney
import com.example.ui.components.rememberXHaptics
import com.example.ui.theme.XTheme

@Composable
fun PlanScreen(
    state: XTrackUiState,
    initialTab: Int = 0,
    canScheduleExactAlarms: Boolean = true,
    onOpenSettings: () -> Unit = {},
    onOpenPerks: () -> Unit = {},
    onOpenCooldownDialog: (BuyItemEntity) -> Unit = {},
    onOpenAdd: (AddSheetRequest) -> Unit,
    onToggleBuy: (BuyItemEntity) -> Unit,
    onDeleteBuy: (BuyItemEntity) -> Unit,
    onQuickAddBuy: (String, String) -> Unit = { _, _ -> },
    onToggleTodo: (TodoEntity) -> Unit,
    onDeleteTodo: (TodoEntity) -> Unit,
    onQuickAddTodo: (String, Long?) -> Unit = { _, _ -> },
    onToggleReminder: (ReminderEntity) -> Unit,
    onDeleteReminder: (ReminderEntity) -> Unit,
    onTabChanged: (Int) -> Unit = {}
) {
    val context = LocalContext.current
    val colors = XTheme.colors
    val today = state.todayEpochDay
    val endWeek = remember(today) { DateUtils.endOfWeek(today) }
    val endMonth = remember(today) { DateUtils.endOfMonth(today) }

    var selectedTab by rememberSaveable(initialTab) { mutableIntStateOf(initialTab.coerceIn(0, 2)) }
    var doneExpanded by remember { mutableStateOf(false) }
    var searchOpen by rememberSaveable { mutableStateOf(false) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var quickBuyText by rememberSaveable { mutableStateOf("") }
    var quickBuyWindowIdx by rememberSaveable { mutableIntStateOf(0) } // 0=Today, 1=Week, 2=Later
    var quickTodoText by rememberSaveable { mutableStateOf("") }
    var quickTodoToday by rememberSaveable { mutableStateOf(true) }

    val listState = rememberLazyListState()

    val effectiveQuery = if (searchOpen) searchQuery.trim() else ""
    val queryLower = effectiveQuery.lowercase()

    LaunchedEffect(selectedTab) {
        onTabChanged(selectedTab.coerceIn(0, 2))
    }

    val dimens = XTheme.dimens
    BoxWithConstraints(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = dimens.maxContentWidth),
            contentPadding = PaddingValues(
                start = dimens.screenHorizontalPad,
                end = dimens.screenHorizontalPad,
                top = dimens.screenTopPad,
                bottom = dimens.screenBottomPad
            ),
            verticalArrangement = Arrangement.spacedBy(dimens.sectionSpacing)
        ) {
        item(key = "plan_header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Plan", style = MaterialTheme.typography.titleLarge, color = colors.foreground)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = {
                            searchOpen = !searchOpen
                            if (!searchOpen) searchQuery = ""
                        },
                        modifier = Modifier.size(48.dp).testTag("plan_search_toggle")
                    ) {
                        Icon(
                            imageVector = if (searchOpen) Icons.Outlined.Close else Icons.Outlined.Search,
                            contentDescription = if (searchOpen) "Close search" else "Search Plan",
                            tint = if (searchOpen) colors.primary else colors.foreground
                        )
                    }
                    IconButton(
                        onClick = onOpenSettings,
                        modifier = Modifier.size(48.dp).testTag("plan_settings_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Settings,
                            contentDescription = "Open Settings",
                            tint = colors.foreground
                        )
                    }
                }
            }
        }

        if (searchOpen) {
            item(key = "plan_search_bar") {
                val searchPlaceholder = when (selectedTab) {
                    0 -> "Search buy items…"
                    1 -> "Search to-dos…"
                    else -> "Search reminders & notes…"
                }
                XInput(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = searchPlaceholder,
                    leadingContent = {
                        Icon(
                            Icons.Outlined.Search,
                            contentDescription = null,
                            tint = colors.mutedForeground,
                            modifier = Modifier.size(18.dp)
                        )
                    },
                    trailingContent = if (searchQuery.isNotEmpty()) {
                        {
                            IconButton(
                                onClick = { searchQuery = "" },
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(
                                    Icons.Outlined.Close,
                                    contentDescription = "Clear search",
                                    tint = colors.mutedForeground,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    } else null,
                    modifier = Modifier.fillMaxWidth().testTag("plan_search_input")
                )
            }
        }

        item(key = "plan_tabs") {
            val buyPending = state.buyItems.count { !it.done }
            val todoPending = state.todos.count { !it.done }
            val remPending = state.reminders.count { !it.done }
            XSegmentedControl(
                options = listOf(
                    if (buyPending > 0) "Buy ($buyPending)" else "Buy",
                    if (todoPending > 0) "To-do ($todoPending)" else "To-do",
                    if (remPending > 0) "Reminders ($remPending)" else "Reminders"
                ),
                selectedIndex = selectedTab.coerceIn(0, 2),
                onSelect = { selectedTab = it; doneExpanded = false },
                modifier = Modifier.fillMaxWidth().testTag("plan_tabs_bar")
            )
        }

        when (selectedTab.coerceIn(0, 2)) {
            0 -> { // Buy
                item(key = "plan_buy_quick_add") {
                    val windowTypes = listOf(BuyDueType.TODAY, BuyDueType.WEEK, BuyDueType.NONE)
                    val windowLabels = listOf("Today", "Week", "Later")
                    val submitQuickBuy = {
                        val clean = quickBuyText.trim()
                        if (clean.isNotEmpty()) {
                            onQuickAddBuy(clean, windowTypes[quickBuyWindowIdx])
                            quickBuyText = ""
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        XInput(
                            value = quickBuyText,
                            onValueChange = { quickBuyText = it },
                            placeholder = "Quick add item to buy…",
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                            keyboardActions = KeyboardActions(onDone = { submitQuickBuy() }),
                            trailingContent = {
                                Box(
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable { quickBuyWindowIdx = (quickBuyWindowIdx + 1) % 3 }
                                        .testTag("plan_buy_quick_window_toggle"),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .defaultMinSize(minWidth = 48.dp, minHeight = 36.dp)
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(colors.secondary)
                                            .border(1.dp, colors.border, RoundedCornerShape(6.dp))
                                            .padding(horizontal = 10.dp, vertical = 6.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = windowLabels[quickBuyWindowIdx],
                                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                                            color = colors.foreground
                                        )
                                    }
                                }
                            },
                            modifier = Modifier.weight(1f).testTag("plan_buy_quick_add_input")
                        )
                        XButton(
                            onClick = submitQuickBuy,
                            enabled = quickBuyText.isNotBlank(),
                            size = XButtonSize.Icon,
                            modifier = Modifier.testTag("plan_buy_quick_add_btn")
                        ) {
                            Icon(Icons.Outlined.Add, contentDescription = "Add buy item", modifier = Modifier.size(20.dp))
                        }
                    }
                }

                val filteredBuy = if (queryLower.isNotEmpty()) {
                    state.buyItems.filter { queryLower in it.name.lowercase() }
                } else {
                    state.buyItems
                }
                val active = filteredBuy.filter { !it.done }
                val done = filteredBuy.filter { it.done }
                if (filteredBuy.isEmpty()) {
                    item {
                        XEmptyState(
                            icon = Icons.Outlined.AddShoppingCart,
                            title = if (queryLower.isNotEmpty()) "No matching buy items" else "Buy list is empty",
                            description = if (queryLower.isNotEmpty()) "Try a different keyword or clear search." else "Type above to quick-add or say \"is mahine black pant lena hai\".",
                            actionLabel = if (queryLower.isNotEmpty()) null else "Add with details",
                            onAction = if (queryLower.isNotEmpty()) null else ({ onOpenAdd(AddSheetRequest(RuleParser.ManualTab.BUY)) })
                        )
                    }
                } else {
                    val groups = listOf(
                        "Today" to active.filter { it.dueType == BuyDueType.TODAY || (it.dueEpochDay != null && it.dueEpochDay <= today) },
                        "This week" to active.filter { it.dueType == BuyDueType.WEEK || (it.dueEpochDay != null && it.dueEpochDay in (today + 1)..endWeek) },
                        "This month" to active.filter { it.dueType == BuyDueType.MONTH || (it.dueEpochDay != null && it.dueEpochDay in (endWeek + 1)..endMonth) },
                        "Later" to active.filter { it.dueType == BuyDueType.NONE || (it.dueEpochDay != null && it.dueEpochDay > endMonth) }
                    ).filter { it.second.isNotEmpty() }

                    groups.forEach { (label, list) ->
                        item(key = "buy_hdr_$label") { PlanGroupHeader(label) }
                        items(list, key = { "buy_${it.id}" }) { buy ->
                            val badge = when (buy.dueType) {
                                BuyDueType.TODAY -> "Today" to XBadgeVariant.Warning
                                BuyDueType.WEEK -> "This week" to XBadgeVariant.Secondary
                                BuyDueType.MONTH -> "This month" to XBadgeVariant.Secondary
                                BuyDueType.DATE -> (buy.dueEpochDay?.let { DateUtils.formatRelativeDay(it, today) } ?: "") to XBadgeVariant.Outline
                                else -> null
                            }
                            val voucher = state.buyVoucherMatches[buy.id]
                            val hint = state.beforeYouPayHints[buy.id]
                            val cooldown = remember(buy, state.prefs.monthlyIncomeHintPaise) {
                                SmartInsightsEngine.evaluateCooldown(buy, state.prefs.monthlyIncomeHintPaise)
                            }
                            val subline = when {
                                hint != null -> "${hint.headline}${if (hint.detail.isNotBlank()) " · ${hint.detail}" else ""}"
                                buy.estimatedPricePaise != null && buy.estimatedPricePaise > 0L ->
                                    "Est. ${privacyMaskedMoney(MoneyUtils.formatInr(buy.estimatedPricePaise))}"
                                else -> null
                            }
                            PlanSwipeRow(
                                modifier = Modifier.animateItem(),
                                title = buy.name,
                                subtitle = subline,
                                checked = buy.done,
                                badge = badge,
                                extraBadges = {
                                    if (voucher != null || cooldown.isCoolingOff || cooldown.isCompleted || cooldown.workEffortLabel != null) {
                                        Row(
                                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            if (voucher != null) {
                                                Box(
                                                    modifier = Modifier
                                                        .minimumInteractiveComponentSize()
                                                        .clip(RoundedCornerShape(999.dp))
                                                        .clickable(onClick = onOpenPerks),
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    XBadge(
                                                        text = voucher.valueInr?.let { "₹$it perk ready" } ?: "Perk match",
                                                        variant = XBadgeVariant.Success,
                                                        leadingIcon = Icons.Outlined.LocalOffer
                                                    )
                                                }
                                            }
                                            if (cooldown.isCoolingOff || cooldown.isCompleted) {
                                                Box(
                                                    modifier = Modifier
                                                        .minimumInteractiveComponentSize()
                                                        .clip(RoundedCornerShape(999.dp))
                                                        .clickable { onOpenCooldownDialog(buy) },
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    XBadge(
                                                        text = cooldown.label,
                                                        variant = if (cooldown.isCompleted) XBadgeVariant.Success else XBadgeVariant.Warning,
                                                        leadingIcon = Icons.Outlined.HourglassBottom
                                                    )
                                                }
                                            }
                                            cooldown.workEffortLabel?.let { effort ->
                                                XBadge(text = effort, variant = XBadgeVariant.Outline)
                                            }
                                        }
                                    }
                                },
                                onToggle = { onToggleBuy(buy) },
                                onClick = { onOpenAdd(AddSheetRequest(RuleParser.ManualTab.BUY, editBuyItem = buy)) },
                                onDelete = { onDeleteBuy(buy) }
                            )
                        }
                    }

                    if (done.isNotEmpty()) {
                        item { DoneToggleHeader(done.size, doneExpanded) { doneExpanded = !doneExpanded } }
                        if (doneExpanded) {
                            items(done, key = { "buy_done_${it.id}" }) { buy ->
                                PlanSwipeRow(
                                    modifier = Modifier.animateItem(),
                                    title = buy.name,
                                    checked = true,
                                    badge = null,
                                    onToggle = { onToggleBuy(buy) },
                                    onClick = { onOpenAdd(AddSheetRequest(RuleParser.ManualTab.BUY, editBuyItem = buy)) },
                                    onDelete = { onDeleteBuy(buy) }
                                )
                            }
                        }
                    }
                }
            }

            1 -> { // To-do
                item(key = "plan_todo_quick_add") {
                    val submitQuickTodo = {
                        val clean = quickTodoText.trim()
                        if (clean.isNotEmpty()) {
                            onQuickAddTodo(clean, if (quickTodoToday) today else null)
                            quickTodoText = ""
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        XInput(
                            value = quickTodoText,
                            onValueChange = { quickTodoText = it },
                            placeholder = "Quick add a to-do…",
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                            keyboardActions = KeyboardActions(onDone = { submitQuickTodo() }),
                            trailingContent = {
                                Box(
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable { quickTodoToday = !quickTodoToday }
                                        .testTag("plan_todo_quick_today_toggle"),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .defaultMinSize(minWidth = 48.dp, minHeight = 36.dp)
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(if (quickTodoToday) colors.primary.copy(alpha = 0.14f) else colors.secondary)
                                            .border(
                                                1.dp,
                                                if (quickTodoToday) colors.primary.copy(alpha = 0.4f) else colors.border,
                                                RoundedCornerShape(6.dp)
                                            )
                                            .padding(horizontal = 10.dp, vertical = 6.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = if (quickTodoToday) "Today" else "No date",
                                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                                            color = if (quickTodoToday) colors.primary else colors.mutedForeground
                                        )
                                    }
                                }
                            },
                            modifier = Modifier.weight(1f).testTag("plan_todo_quick_add_input")
                        )
                        XButton(
                            onClick = submitQuickTodo,
                            enabled = quickTodoText.isNotBlank(),
                            size = XButtonSize.Icon,
                            modifier = Modifier.testTag("plan_todo_quick_add_btn")
                        ) {
                            Icon(Icons.Outlined.Add, contentDescription = "Add to-do", modifier = Modifier.size(20.dp))
                        }
                    }
                }

                val filteredTodos = if (queryLower.isNotEmpty()) {
                    state.todos.filter { queryLower in it.title.lowercase() }
                } else {
                    state.todos
                }
                val active = filteredTodos.filter { !it.done }
                val done = filteredTodos.filter { it.done }
                if (filteredTodos.isEmpty()) {
                    item {
                        XEmptyState(
                            icon = Icons.Outlined.CheckBox,
                            title = if (queryLower.isNotEmpty()) "No matching to-dos" else "No to-dos yet",
                            description = if (queryLower.isNotEmpty()) "Try another search keyword." else "Type above to add a task instantly or capture one by voice.",
                            actionLabel = if (queryLower.isNotEmpty()) null else "Add with details",
                            onAction = if (queryLower.isNotEmpty()) null else ({ onOpenAdd(AddSheetRequest(RuleParser.ManualTab.TODO)) })
                        )
                    }
                } else {
                    val groups = listOf(
                        "Today & Overdue" to active.filter { it.dueEpochDay != null && it.dueEpochDay <= today },
                        "This week" to active.filter { it.dueEpochDay != null && it.dueEpochDay in (today + 1)..endWeek },
                        "This month" to active.filter { it.dueEpochDay != null && it.dueEpochDay in (endWeek + 1)..endMonth },
                        "Later" to active.filter { it.dueEpochDay == null || it.dueEpochDay > endMonth }
                    ).filter { it.second.isNotEmpty() }

                    groups.forEach { (label, list) ->
                        item(key = "todo_hdr_$label") { PlanGroupHeader(label) }
                        items(list, key = { "todo_${it.id}" }) { todo ->
                            val badge = todo.dueEpochDay?.let { d ->
                                when {
                                    d < today -> "Overdue" to XBadgeVariant.Destructive
                                    d == today -> "Today" to XBadgeVariant.Warning
                                    else -> DateUtils.formatRelativeDay(d, today) to XBadgeVariant.Secondary
                                }
                            }
                            PlanSwipeRow(
                                modifier = Modifier.animateItem(),
                                title = todo.title,
                                checked = todo.done,
                                badge = badge,
                                onToggle = { onToggleTodo(todo) },
                                onClick = { onOpenAdd(AddSheetRequest(RuleParser.ManualTab.TODO, editTodo = todo)) },
                                onDelete = { onDeleteTodo(todo) }
                            )
                        }
                    }

                    if (done.isNotEmpty()) {
                        item { DoneToggleHeader(done.size, doneExpanded) { doneExpanded = !doneExpanded } }
                        if (doneExpanded) {
                            items(done, key = { "todo_done_${it.id}" }) { todo ->
                                PlanSwipeRow(
                                    modifier = Modifier.animateItem(),
                                    title = todo.title,
                                    checked = true,
                                    badge = null,
                                    onToggle = { onToggleTodo(todo) },
                                    onClick = { onOpenAdd(AddSheetRequest(RuleParser.ManualTab.TODO, editTodo = todo)) },
                                    onDelete = { onDeleteTodo(todo) }
                                )
                            }
                        }
                    }
                }
            }

            else -> { // Reminders
                if (!canScheduleExactAlarms && state.reminders.any { !it.done }) {
                    item(key = "plan_exact_alarm_banner") {
                        HomeExactAlarmBanner(
                            onEnableClick = {
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                                    val i = Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM).apply {
                                        data = Uri.parse("package:${context.packageName}")
                                    }
                                    runCatching { context.startActivity(i) }
                                } else {
                                    onOpenSettings()
                                }
                            }
                        )
                    }
                }
                val filteredReminders = if (queryLower.isNotEmpty()) {
                    state.reminders.filter {
                        queryLower in it.title.lowercase() ||
                            queryLower in (it.note?.lowercase().orEmpty())
                    }
                } else {
                    state.reminders
                }
                val active = filteredReminders.filter { !it.done }
                val done = filteredReminders
                    .filter { it.done }
                    .sortedByDescending { it.completedAt ?: it.createdAt }
                if (filteredReminders.isEmpty()) {
                    item {
                        XEmptyState(
                            icon = Icons.Outlined.NotificationsActive,
                            title = if (queryLower.isNotEmpty()) "No matching reminders" else "No reminders yet",
                            description = if (queryLower.isNotEmpty()) "Try another search keyword." else "Anniversaries, bills, and follow-ups alert you on the day and 1 day before.",
                            actionLabel = if (queryLower.isNotEmpty()) null else "Add reminder",
                            onAction = if (queryLower.isNotEmpty()) null else ({ onOpenAdd(AddSheetRequest(RuleParser.ManualTab.REMINDER)) })
                        )
                    }
                } else {
                    val groups = listOf(
                        "Today & Overdue" to active.filter { it.epochDay <= today },
                        "This week" to active.filter { it.epochDay in (today + 1)..endWeek },
                        "This month" to active.filter { it.epochDay in (endWeek + 1)..endMonth },
                        "Later" to active.filter { it.epochDay > endMonth }
                    ).filter { it.second.isNotEmpty() }

                    groups.forEach { (label, list) ->
                        item(key = "rem_hdr_$label") { PlanGroupHeader(label) }
                        items(list, key = { "rem_${it.id}" }) { rem ->
                            val time12 = DateUtils.formatTime12h(rem.timeOfDay)
                            val badge = when {
                                rem.epochDay < today -> "Overdue · ${DateUtils.formatRelativeDay(rem.epochDay, today)}" to XBadgeVariant.Destructive
                                rem.epochDay == today -> "Today · $time12" to XBadgeVariant.Warning
                                else -> "${DateUtils.formatRelativeDay(rem.epochDay, today)} · $time12" to XBadgeVariant.Secondary
                            }
                            val anchor = if (rem.anchorDay in 1..31) rem.anchorDay else DateUtils.epochDayToYmd(rem.epochDay).third
                            val repLabel = when (rem.repeat) {
                                ReminderRepeat.DAILY -> "Every day"
                                ReminderRepeat.WEEKLY -> "Every ${DateUtils.dayOfWeekShortName(rem.epochDay)}"
                                ReminderRepeat.MONTHLY -> "Monthly · ${DateUtils.formatOrdinalDay(anchor)}"
                                ReminderRepeat.YEARLY -> "Yearly"
                                else -> null
                            }
                            PlanSwipeRow(
                                modifier = Modifier.animateItem(),
                                title = rem.title,
                                subtitle = rem.note,
                                checked = rem.done,
                                badge = badge,
                                repeatBadge = repLabel,
                                onToggle = { onToggleReminder(rem) },
                                onClick = { onOpenAdd(AddSheetRequest(RuleParser.ManualTab.REMINDER, editReminder = rem)) },
                                onDelete = { onDeleteReminder(rem) }
                            )
                        }
                    }

                    if (done.isNotEmpty()) {
                        item {
                            DoneToggleHeader(
                                count = done.size,
                                expanded = doneExpanded,
                                title = "Completed history",
                                onToggle = { doneExpanded = !doneExpanded }
                            )
                        }
                        if (doneExpanded) {
                            items(done, key = { "rem_done_${it.id}" }) { rem ->
                                val time12 = DateUtils.formatTime12h(rem.timeOfDay)
                                val anchor = if (rem.anchorDay in 1..31) rem.anchorDay else DateUtils.epochDayToYmd(rem.epochDay).third
                                val repLabel = when (rem.repeat) {
                                    ReminderRepeat.DAILY -> "Every day"
                                    ReminderRepeat.WEEKLY -> "Every ${DateUtils.dayOfWeekShortName(rem.epochDay)}"
                                    ReminderRepeat.MONTHLY -> "Monthly · ${DateUtils.formatOrdinalDay(anchor)}"
                                    ReminderRepeat.YEARLY -> "Yearly"
                                    else -> null
                                }
                                val doneTimeLabel = "Completed ${DateUtils.formatDateTimeMillis(rem.completedAt ?: rem.createdAt)}"
                                val historySubtitle = if (!rem.note.isNullOrBlank()) {
                                    "${rem.note} · $doneTimeLabel"
                                } else {
                                    doneTimeLabel
                                }
                                PlanSwipeRow(
                                    modifier = Modifier.animateItem(),
                                    title = rem.title,
                                    subtitle = historySubtitle,
                                    checked = true,
                                    badge = "${DateUtils.formatShortDate(rem.epochDay)} · $time12" to XBadgeVariant.Outline,
                                    repeatBadge = repLabel,
                                    onToggle = { onToggleReminder(rem) },
                                    onClick = { onOpenAdd(AddSheetRequest(RuleParser.ManualTab.REMINDER, editReminder = rem)) },
                                    onDelete = { onDeleteReminder(rem) }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
    }
}

@Composable
private fun PlanGroupHeader(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
        color = XTheme.colors.mutedForeground,
        modifier = Modifier.padding(top = 4.dp)
    )
}

@Composable
private fun DoneToggleHeader(
    count: Int,
    expanded: Boolean,
    title: String = "Done",
    onToggle: () -> Unit
) {
    val colors = XTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 48.dp)
            .clickable(onClick = onToggle)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text("$title ($count)", style = MaterialTheme.typography.labelLarge, color = colors.mutedForeground)
        Icon(
            imageVector = if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
            contentDescription = "Toggle completed items",
            tint = colors.mutedForeground
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PlanSwipeRow(
    title: String,
    checked: Boolean,
    badge: Pair<String, XBadgeVariant>?,
    onToggle: () -> Unit,
    onClick: () -> Unit,
    onDelete: () -> Unit,
    subtitle: String? = null,
    repeatBadge: String? = null,
    modifier: Modifier = Modifier,
    extraBadges: (@Composable () -> Unit)? = null
) {
    val colors = XTheme.colors
    val xHaptics = rememberXHaptics()
    val dismissState = rememberSwipeToDismissBoxState(
        confirmValueChange = { target ->
            when (target) {
                SwipeToDismissBoxValue.EndToStart -> {
                    xHaptics.destructive()
                    onDelete()
                    true
                }
                SwipeToDismissBoxValue.StartToEnd -> {
                    xHaptics.confirm()
                    onToggle()
                    false
                }
                else -> false
            }
        },
        positionalThreshold = { totalDistance -> totalDistance * 0.40f }
    )
    val crossedThreshold = dismissState.targetValue != SwipeToDismissBoxValue.Settled
    LaunchedEffect(crossedThreshold) {
        if (crossedThreshold) xHaptics.tick()
    }
    val iconScale by animateFloatAsState(
        targetValue = if (crossedThreshold) 1.22f else 0.88f,
        animationSpec = spring(dampingRatio = 0.6f, stiffness = 460f),
        label = "plan_swipe_icon_scale"
    )

    SwipeToDismissBox(
        state = dismissState,
        enableDismissFromStartToEnd = true,
        enableDismissFromEndToStart = true,
        modifier = modifier,
        backgroundContent = {
            val swipingToDelete = dismissState.dismissDirection == SwipeToDismissBoxValue.EndToStart ||
                dismissState.targetValue == SwipeToDismissBoxValue.EndToStart
            val swipingToComplete = dismissState.dismissDirection == SwipeToDismissBoxValue.StartToEnd ||
                dismissState.targetValue == SwipeToDismissBoxValue.StartToEnd
            val shape = RoundedCornerShape(if (colors.isGlass) 20.dp else 12.dp)
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(shape)
                    .background(
                        when {
                            swipingToDelete -> colors.destructiveMuted
                            swipingToComplete -> colors.successMuted
                            else -> Color.Transparent
                        }
                    )
                    .padding(horizontal = 20.dp),
                contentAlignment = if (swipingToComplete) Alignment.CenterStart else Alignment.CenterEnd
            ) {
                when {
                    swipingToComplete -> Icon(
                        Icons.Outlined.Check,
                        contentDescription = if (checked) "Reopen" else "Complete",
                        tint = colors.success,
                        modifier = Modifier.graphicsLayer {
                            scaleX = iconScale
                            scaleY = iconScale
                        }
                    )
                    swipingToDelete -> Icon(
                        Icons.Outlined.DeleteOutline,
                        contentDescription = "Delete",
                        tint = colors.destructive,
                        modifier = Modifier.graphicsLayer {
                            scaleX = iconScale
                            scaleY = iconScale
                        }
                    )
                }
            }
        }
    ) {
        XCard(onClick = onClick, contentPadding = 10.dp) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                XCheckbox(
                    checked = checked,
                    onCheckedChange = {
                        xHaptics.confirm()
                        onToggle()
                    },
                    contentDescription = "Toggle $title"
                )
                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.bodyMedium.copy(
                            textDecoration = if (checked) TextDecoration.LineThrough else TextDecoration.None
                        ),
                        color = if (checked) colors.mutedForeground else colors.foreground,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (!subtitle.isNullOrBlank()) {
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.mutedForeground,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (repeatBadge != null) {
                        Spacer(Modifier.size(4.dp))
                        XBadge(text = repeatBadge, variant = XBadgeVariant.Outline, leadingIcon = Icons.Outlined.Repeat)
                    }
                    if (extraBadges != null) {
                        Spacer(Modifier.size(4.dp))
                        extraBadges()
                    }
                }
                if (badge != null && badge.first.isNotBlank()) {
                    XBadge(text = badge.first, variant = badge.second)
                }
            }
        }
    }
}
