package com.example.domain

/**
 * Supported Home dashboard sections in default order.
 * Critical sections ([OVERVIEW], [NEEDS_ATTENTION]) cannot be hidden so urgent financial
 * warnings remain accessible regardless of customization.
 */
enum class HomeSectionId(
    val key: String,
    val label: String,
    val description: String,
    val canHide: Boolean
) {
    OVERVIEW(
        key = "overview",
        label = "Financial overview",
        description = "Available to spend, today & month spend, upcoming bills",
        canHide = false
    ),
    COMPOSER(
        key = "composer",
        label = "Quick capture",
        description = "Type, speak, scan receipts, or ask AI",
        canHide = true
    ),
    NEEDS_ATTENTION(
        key = "needs_attention",
        label = "Needs attention",
        description = "Critical alerts, overdue bills, pending reviews & vouchers",
        canHide = false
    ),
    RECENT_TX(
        key = "recent_tx",
        label = "Recent transactions",
        description = "Latest 3–5 expenses, income & transfers",
        canHide = true
    ),
    TODAY_UPCOMING(
        key = "today_upcoming",
        label = "Today & upcoming",
        description = "Reminders, buy list & tasks grouped by urgency",
        canHide = true
    ),
    INSIGHTS(
        key = "insights",
        label = "Secondary insights",
        description = "Spending pace & calm weekly check-ins",
        canHide = true
    );

    companion object {
        val DEFAULT_ORDER: List<HomeSectionId> = listOf(
            OVERVIEW,
            COMPOSER,
            NEEDS_ATTENTION,
            RECENT_TX,
            TODAY_UPCOMING,
            INSIGHTS
        )

        fun fromKey(key: String): HomeSectionId? = entries.firstOrNull { it.key == key }
    }
}

enum class HomeSummaryMetric(val label: String, val subtitle: String) {
    AVAILABLE_TO_SPEND("Available to spend", "Bank & cash minus bills & buffer"),
    TODAY_SPENT("Spent today", "Total outflow for today"),
    MONTH_SPENT("Spent this month", "Current calendar month outflow"),
    UPCOMING_OBLIGATIONS("Upcoming bills", "Recurring bills due in next 7 days")
}

object HomeLayoutCodec {
    fun encodeOrder(order: List<HomeSectionId>): String =
        normalizeOrder(order).joinToString(",") { it.key }

    fun decodeOrder(csv: String): List<HomeSectionId> {
        if (csv.isBlank()) return HomeSectionId.DEFAULT_ORDER
        val parsed = csv.split(",")
            .mapNotNull { HomeSectionId.fromKey(it.trim()) }
            .distinct()
        return normalizeOrder(parsed)
    }

    fun normalizeOrder(order: List<HomeSectionId>): List<HomeSectionId> {
        val result = order.distinct().toMutableList()
        HomeSectionId.DEFAULT_ORDER.forEach { sec ->
            if (sec !in result) result.add(sec)
        }
        return result
    }

    fun encodeHidden(hidden: Set<HomeSectionId>): String =
        hidden.filter { it.canHide }.joinToString(",") { it.key }

    fun decodeHidden(csv: String): Set<HomeSectionId> {
        if (csv.isBlank()) return emptySet()
        return csv.split(",")
            .mapNotNull { HomeSectionId.fromKey(it.trim()) }
            .filter { it.canHide }
            .toSet()
    }
}
