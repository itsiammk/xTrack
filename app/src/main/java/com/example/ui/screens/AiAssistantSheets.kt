package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.ai.AiQueryAnswer
import com.example.ai.MonthlyBriefResult
import com.example.domain.util.DateUtils
import com.example.ui.components.XBadge
import com.example.ui.components.XBadgeVariant
import com.example.ui.components.XButton
import com.example.ui.components.XButtonSize
import com.example.ui.components.XButtonVariant
import com.example.ui.components.XCard
import com.example.ui.components.XChip
import com.example.ui.components.XInput
import com.example.ui.components.XSeparator
import com.example.ui.components.XSheet
import com.example.ui.theme.XTheme

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AskYourDataSheet(
    initialQuery: String,
    fromComposer: Boolean,
    isLoading: Boolean,
    answer: AiQueryAnswer?,
    errorMessage: String?,
    onAsk: (String) -> Unit,
    onNavigateRoute: (String) -> Unit,
    onLogAsEntry: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val colors = XTheme.colors
    var query by remember(initialQuery) { mutableStateOf(initialQuery) }

    LaunchedEffect(initialQuery) {
        if (initialQuery.isNotBlank() && query != initialQuery) {
            query = initialQuery
        }
    }

    val quickPrompts = remember {
        listOf(
            "This month's spend?",
            "Who owes me?",
            "Expiring rewards?",
            "Compare vs last month"
        )
    }

    XSheet(
        onDismiss = onDismiss,
        title = "Ask xTrack AI",
        subtitle = "Answers strictly from your local data · Coupon codes excluded"
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f, fill = false)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Quick prompt chips
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                quickPrompts.forEach { prompt ->
                    XChip(
                        label = prompt,
                        selected = query.equals(prompt, ignoreCase = true),
                        onClick = {
                            query = prompt
                            onAsk(prompt)
                        }
                    )
                }
            }

            // Question input + Ask button
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                XInput(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = "e.g. How much did I spend on food this month?",
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(
                        onSend = { if (query.isNotBlank() && !isLoading) onAsk(query) }
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("ask_ai_input")
                )
                XButton(
                    onClick = { if (query.isNotBlank()) onAsk(query) },
                    enabled = query.isNotBlank() && !isLoading,
                    modifier = Modifier.testTag("ask_ai_send_button")
                ) {
                    if (isLoading) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = colors.primaryForeground
                        )
                    } else {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.Send,
                            contentDescription = "Ask AI",
                            modifier = Modifier.size(16.dp)
                        )
                        Text("Ask")
                    }
                }
            }

            // Loading indicator
            if (isLoading) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(colors.muted.copy(alpha = 0.6f))
                        .border(1.dp, colors.border, RoundedCornerShape(10.dp))
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = colors.foreground
                    )
                    Text(
                        text = "Checking your local summaries…",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.mutedForeground
                    )
                }
            }

            // Error box
            if (!errorMessage.isNullOrBlank()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(colors.destructiveMuted)
                        .border(1.dp, colors.destructive.copy(alpha = 0.45f), RoundedCornerShape(10.dp))
                        .padding(12.dp)
                ) {
                    Text(
                        text = errorMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.destructive
                    )
                }
            }

            // Answer card
            if (answer != null && !isLoading) {
                XCard(
                    contentPadding = 14.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("ask_ai_answer_card")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.AutoAwesome,
                            contentDescription = null,
                            tint = colors.foreground,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = answer.headline,
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = colors.foreground
                        )
                    }
                    if (answer.bullets.isNotEmpty()) {
                        Spacer(Modifier.height(10.dp))
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            answer.bullets.forEach { bullet ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.Top
                                ) {
                                    Text(
                                        text = "•",
                                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold),
                                        color = colors.mutedForeground
                                    )
                                    Text(
                                        text = bullet,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = colors.foreground,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                        }
                    }
                    if (!answer.suggestedRoute.isNullOrBlank()) {
                        Spacer(Modifier.height(12.dp))
                        XSeparator()
                        Spacer(Modifier.height(10.dp))
                        XButton(
                            onClick = { onNavigateRoute(answer.suggestedRoute) },
                            variant = XButtonVariant.Outline,
                            size = XButtonSize.Sm,
                            modifier = Modifier.testTag("ask_ai_navigate_button")
                        ) {
                            Text(answer.suggestedActionLabel?.takeIf { it.isNotBlank() } ?: "Open ${answer.suggestedRoute}")
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.ArrowForward,
                                contentDescription = null,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                    }
                }
            }

            // Fallback when auto-routed from Home composer
            if (fromComposer && query.isNotBlank()) {
                Text(
                    text = "Meant to log this as an entry instead?",
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.mutedForeground,
                    textDecoration = TextDecoration.Underline,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .clickable { onLogAsEntry(query) }
                        .padding(vertical = 6.dp, horizontal = 4.dp)
                        .testTag("ask_ai_log_as_entry")
                )
            }
        }
    }
}

@Composable
fun MonthlyBriefCard(
    brief: MonthlyBriefResult?,
    isLoading: Boolean,
    errorMessage: String?,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = XTheme.colors
    var expanded by rememberSaveable { mutableStateOf(false) }

    XCard(contentPadding = 14.dp, modifier = modifier.fillMaxWidth().testTag("monthly_brief_card")) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .weight(1f)
                    .minimumInteractiveComponentSize()
                    .clickable(enabled = brief != null) { expanded = !expanded }
            ) {
                Icon(
                    imageVector = Icons.Outlined.AutoAwesome,
                    contentDescription = null,
                    tint = colors.foreground,
                    modifier = Modifier.size(18.dp)
                )
                Column {
                    Text(
                        text = "Monthly AI Brief",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = colors.foreground
                    )
                    val subtitle = when {
                        brief != null && !expanded -> brief.headline
                        brief != null && brief.generatedAtMillis > 0L ->
                            "${brief.monthKey} · Updated ${DateUtils.formatDateTimeMillis(brief.generatedAtMillis)}"
                        brief != null -> brief.monthKey
                        else -> "On-demand spend, budget & rewards insights"
                    }
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.mutedForeground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                XButton(
                    onClick = onRefresh,
                    variant = XButtonVariant.Outline,
                    size = XButtonSize.Sm,
                    enabled = !isLoading,
                    modifier = Modifier.testTag("monthly_brief_refresh_button")
                ) {
                    if (isLoading) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(14.dp),
                            strokeWidth = 2.dp,
                            color = colors.foreground
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Outlined.Refresh,
                            contentDescription = null,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                    Text(if (brief == null) "Generate" else "Refresh")
                }
                if (brief != null) {
                    IconButton(
                        onClick = { expanded = !expanded },
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            imageVector = if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                            contentDescription = if (expanded) "Collapse brief" else "Expand brief",
                            tint = colors.mutedForeground,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }

        if (!errorMessage.isNullOrBlank()) {
            Spacer(Modifier.height(10.dp))
            Text(
                text = errorMessage,
                style = MaterialTheme.typography.bodySmall,
                color = colors.destructive
            )
        }

        AnimatedVisibility(visible = brief != null && expanded) {
            if (brief != null) {
                Column(modifier = Modifier.padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = brief.headline,
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                        color = colors.foreground
                    )
                    if (brief.insights.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            brief.insights.forEach { insight ->
                                val (tagLabel, tagVariant) = when (insight.tag.uppercase()) {
                                    "SPEND_SPIKE" -> "Spend spike" to XBadgeVariant.Destructive
                                    "BUDGET_WATCH" -> "Budget watch" to XBadgeVariant.Warning
                                    "REWARD_ALERT" -> "Reward alert" to XBadgeVariant.Warning
                                    else -> "Cashflow tip" to XBadgeVariant.Success
                                }
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(colors.muted.copy(alpha = 0.55f))
                                        .border(1.dp, colors.border, RoundedCornerShape(8.dp))
                                        .padding(10.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        XBadge(text = tagLabel, variant = tagVariant)
                                        Text(
                                            text = insight.title,
                                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                            color = colors.foreground
                                        )
                                    }
                                    Text(
                                        text = insight.detail,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = colors.mutedForeground
                                    )
                                }
                            }
                        }
                    }
                    if (brief.actionTip.isNotBlank()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(colors.successMuted)
                                .border(1.dp, colors.success.copy(alpha = 0.35f), RoundedCornerShape(8.dp))
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Lightbulb,
                                contentDescription = null,
                                tint = colors.success,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = "This week's tip: ${brief.actionTip}",
                                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                                color = colors.foreground
                            )
                        }
                    }
                }
            }
        }
    }
}
