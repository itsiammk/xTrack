package com.example.domain

import com.example.data.local.AccountEntity
import com.example.data.local.AccountType
import com.example.data.local.BuyDueType
import com.example.data.local.BuyItemEntity
import com.example.data.local.LedgerEntryEntity
import com.example.data.local.LedgerKind
import com.example.data.local.PersonEntity
import com.example.data.local.RecurringRuleEntity
import com.example.data.local.ReminderEntity
import com.example.data.local.TodoEntity
import com.example.data.local.TransactionEntity
import com.example.data.local.TransactionType
import com.example.domain.util.AccountTotalsSummary
import com.example.domain.util.DateUtils
import com.example.domain.util.LedgerCalculator
import com.example.domain.util.MoneyUtils
import com.example.rewards.RewardCardEntity
import com.example.rewards.RewardCardType
import com.example.rewards.RewardCycleCalculator
import com.example.rewards.RewardOfferEntity
import com.example.rewards.RewardRedemptionEntity
import org.json.JSONObject
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.roundToLong

enum class SmartNudgeKind {
    SMS_INBOX_READY,
    EXPIRY_RESCUE,
    GHOST_MONEY_PAYDAY,
    SUBSCRIPTION_RADAR,
    SALARY_RESET,
    WEEKLY_RESET,
    COOLING_OFF_READY
}

data class SmartNudge(
    val id: String,
    val kind: SmartNudgeKind,
    val title: String,
    val subtitle: String,
    val ctaLabel: String,
    val priority: Int,
    val relatedId: Long? = null,
    val dismissible: Boolean = true
)

enum class SafeToSpendHealth {
    HEALTHY,
    LOW,
    NEGATIVE,
    INCOMPLETE_ACCOUNTS,
    UNVERIFIED_BALANCES,
    PENDING_TRANSACTIONS
}

data class UpcomingBillItem(
    val ruleId: Long,
    val title: String,
    val dueEpochDay: Long,
    val amountPaise: Long
)

data class BalanceBreakdown(
    val bankAndCashPaise: Long,
    val cardDuePaise: Long,
    val netBalancePaise: Long,
    val upcomingBills7DaysPaise: Long,
    val minBalanceBufferPaise: Long,
    val finalAvailablePaise: Long,
    val upcomingBills: List<UpcomingBillItem>
)

data class SafeToSpendSummary(
    val accountTotals: AccountTotalsSummary,
    val upcomingBills7DaysPaise: Long,
    val safeToSpendPaise: Long,
    val spentTodayPaise: Long,
    val receivedTodayPaise: Long,
    val spentThisMonthPaise: Long = 0L,
    val avgPrev6DaysPaise: Long,
    val percentDeltaVsAvg: Long,
    val isUnderOrEqualAvg: Boolean,
    val minBalanceBufferPaise: Long = 0L,
    val pendingInboxCount: Int = 0,
    val health: SafeToSpendHealth = SafeToSpendHealth.HEALTHY,
    val statusHeadline: String = "Available to spend",
    val statusMessage: String = "Based on your accounts minus upcoming 7-day bills",
    val suppressCelebration: Boolean = false,
    val breakdown: BalanceBreakdown? = null
)

data class BuyVoucherMatch(
    val buyItemId: Long,
    val offerId: Long,
    val redemptionId: Long?,
    val offerTitle: String,
    val cardName: String,
    val valueInr: Long?,
    val codeExpiryEpochDay: Long?,
    val daysUntilExpiry: Long?,
    val hasSavedCode: Boolean,
    val matchReason: String
)

data class BeforeYouPayHint(
    val buyItemId: Long,
    val headline: String,
    val detail: String,
    val recommendedCardName: String?,
    val matchedVoucher: BuyVoucherMatch?,
    val safeToSpendAfterPaise: Long?
)

data class CooldownStatus(
    val isCoolingOff: Boolean,
    val isCompleted: Boolean,
    val remainingHours: Long,
    val remainingMinutes: Long,
    val label: String,
    val workEffortLabel: String?
)

enum class ExpiryUrgencyTier {
    QUIET_7D,
    MATCH_BUY_48H,
    URGENT_24H
}

data class ExpiryRescueItem(
    val offer: RewardOfferEntity,
    val card: RewardCardEntity?,
    val redemption: RewardRedemptionEntity,
    val daysLeft: Long,
    val tier: ExpiryUrgencyTier,
    val matchedBuyName: String?
)

data class SubscriptionRadarItem(
    val merchantKey: String,
    val displayName: String,
    val latestAmountPaise: Long,
    val previousAmountPaise: Long?,
    val deltaPercent: Int,
    val occurrences: Int,
    val lastDateEpochDay: Long,
    val estimatedNextEpochDay: Long,
    val isPriceHike: Boolean,
    val isRenewalSoon: Boolean
)

data class GhostMoneyItem(
    val person: PersonEntity,
    val netOwedToMePaise: Long,
    val oldestOpenEpochDay: Long,
    val daysOpen: Long,
    val isPaydayPriority: Boolean,
    val gentleHinglishMessage: String
)

data class AutoOffsetCandidate(
    val personId: Long,
    val personName: String,
    val currentOwedToMePaise: Long,
    val incomingAmountPaise: Long,
    val resultingBalancePaise: Long
)

data class BuyMatchCandidate(
    val buyItem: BuyItemEntity,
    val score: Int
)

data class CardMilestoneHint(
    val card: RewardCardEntity,
    val availableOfferCount: Int,
    val availableValueInr: Long,
    val plannedBuyTotalPaise: Long,
    val hintText: String
)

data class SalaryResetCandidate(
    val transaction: TransactionEntity,
    val cardDuePaise: Long,
    val activeBudgetCount: Int
)

data class WeeklyResetSummary(
    val pendingInboxCount: Int,
    val unsettledOwedToMePaise: Long,
    val unredeemedPerksInr: Long,
    val overdueTasksCount: Int,
    val spentLast7DaysPaise: Long
)

/**
 * Pure Kotlin behavioural economics & cross-module intelligence engine for xTrack.
 * Runs strictly on-device with zero network dependencies.
 */
object SmartInsightsEngine {

    private val MERCHANT_KEYWORDS: Map<String, List<String>> = mapOf(
        "myntra" to listOf("shoes", "sneaker", "jacket", "shirt", "kurta", "dress", "jeans", "clothes", "apparel", "fashion", "myntra"),
        "amazon" to listOf("keyboard", "mouse", "charger", "cable", "book", "earphone", "headphone", "ssd", "monitor", "kindle", "amazon", "electronics"),
        "flipkart" to listOf("phone", "laptop", "tv", "fridge", "mixer", "flipkart", "appliance", "furniture"),
        "swiggy" to listOf("food", "dinner", "lunch", "biryani", "pizza", "swiggy", "instamart", "groceries", "snacks"),
        "zomato" to listOf("food", "dinner", "lunch", "restaurant", "zomato", "cake", "coffee"),
        "blinkit" to listOf("grocery", "groceries", "milk", "eggs", "fruits", "blinkit", "zepto"),
        "bigbasket" to listOf("grocery", "groceries", "rice", "atta", "oil", "bigbasket"),
        "bookmyshow" to listOf("movie", "ticket", "tickets", "concert", "show", "bookmyshow", "pvr"),
        "nykaa" to listOf("skincare", "sunscreen", "perfume", "makeup", "shampoo", "nykaa"),
        "uber" to listOf("cab", "ride", "airport", "uber", "ola"),
        "flight" to listOf("flight", "trip", "travel", "hotel", "makemytop", "mmt", "cleartrip", "yatra", "ixigo"),
        "fuel" to listOf("petrol", "diesel", "fuel", "tank")
    )

    private val STOP_WORDS = setOf(
        "buy", "get", "order", "for", "with", "the", "and", "from", "new", "rs", "inr",
        "voucher", "coupon", "gift", "card", "offer", "reward", "worth", "flat", "off"
    )

    private fun tokenize(raw: String): Set<String> =
        raw.lowercase(Locale.US)
            .split(Regex("[^a-z0-9]+"))
            .map { it.trim() }
            .filter { it.length >= 3 && it !in STOP_WORDS }
            .toSet()

    fun computeSafeToSpend(
        accounts: List<AccountEntity>,
        accountBalances: Map<Long, Long>,
        transactions: List<TransactionEntity>,
        recurringRules: List<RecurringRuleEntity>,
        todayEpochDay: Long = DateUtils.todayEpochDay(),
        minBalanceBufferPaise: Long = 0L,
        pendingActionableCount: Int = 0
    ): SafeToSpendSummary {
        val totals = LedgerCalculator.computeAccountTotalsBreakdown(accounts, accountBalances)
        val pace = LedgerCalculator.computeDailySpendPace(transactions, todayEpochDay)
        val dueHorizon = todayEpochDay + 7L
        val upcomingBillItems = recurringRules
            .filter { it.active && it.nextDueEpochDay in todayEpochDay..dueHorizon }
            .sortedBy { it.nextDueEpochDay }
            .map { rule ->
                UpcomingBillItem(
                    ruleId = rule.id,
                    title = rule.title.ifBlank { "Scheduled bill" },
                    dueEpochDay = rule.nextDueEpochDay,
                    amountPaise = rule.amountPaise
                )
            }
        val upcomingBills = upcomingBillItems.sumOf { it.amountPaise }
        val buffer = minBalanceBufferPaise.coerceAtLeast(0L)
        val safePaise = totals.netPaise - upcomingBills - buffer

        val (year, month, _) = DateUtils.epochDayToYmd(todayEpochDay)
        val monthStart = DateUtils.ymdToEpochDay(year, month, 1)
        val monthSpent = LedgerCalculator.summarizeTransactionsForRange(
            transactions = transactions,
            startEpochDay = monthStart,
            endEpochDay = todayEpochDay
        ).spentPaise

        val activeLiquidAccounts = accounts.filter { !it.archived && !it.type.equals(AccountType.CREDIT_CARD, ignoreCase = true) }
        val hasIncompleteAccounts = accounts.none { !it.archived } || activeLiquidAccounts.isEmpty()
        val hasUnverifiedBalances = !hasIncompleteAccounts &&
            totals.bankAndCashPaise == 0L &&
            totals.cardDuePaise == 0L &&
            transactions.isNotEmpty()
        val lowThreshold = maxOf(500_000L, (upcomingBills * 0.25).roundToLong()) // ₹5,000 or 25% of upcoming bills

        val health = when {
            hasIncompleteAccounts -> SafeToSpendHealth.INCOMPLETE_ACCOUNTS
            safePaise < 0L -> SafeToSpendHealth.NEGATIVE
            hasUnverifiedBalances -> SafeToSpendHealth.UNVERIFIED_BALANCES
            pendingActionableCount > 0 -> SafeToSpendHealth.PENDING_TRANSACTIONS
            upcomingBills > 0L && safePaise < lowThreshold -> SafeToSpendHealth.LOW
            else -> SafeToSpendHealth.HEALTHY
        }

        val (headline, message) = when (health) {
            SafeToSpendHealth.INCOMPLETE_ACCOUNTS ->
                "Complete account setup to calculate your balance" to "Add a bank, cash, or wallet account to see what's safe to spend."
            SafeToSpendHealth.NEGATIVE ->
                "Projected shortfall of ${MoneyUtils.formatInr(abs(safePaise))}" to "Upcoming obligations exceed your current available balance."
            SafeToSpendHealth.UNVERIFIED_BALANCES ->
                "Review your account balances" to "Your recorded balances look empty compared to recent activity."
            SafeToSpendHealth.PENDING_TRANSACTIONS ->
                "Your balance may change after review" to "$pendingActionableCount pending item${if (pendingActionableCount == 1) "" else "s"} in Inbox not yet counted."
            SafeToSpendHealth.LOW ->
                "Upcoming bills may reduce your available balance" to "${MoneyUtils.formatInr(upcomingBills)} due within the next 7 days."
            SafeToSpendHealth.HEALTHY ->
                "Available to spend" to buildString {
                    append("Bank & cash minus card due")
                    if (upcomingBills > 0L) append(" & 7-day bills")
                    if (buffer > 0L) append(" & buffer")
                }
        }

        val suppressCelebration = health != SafeToSpendHealth.HEALTHY

        return SafeToSpendSummary(
            accountTotals = totals,
            upcomingBills7DaysPaise = upcomingBills,
            safeToSpendPaise = safePaise,
            spentTodayPaise = pace.spentTodayPaise,
            receivedTodayPaise = pace.receivedTodayPaise,
            spentThisMonthPaise = monthSpent,
            avgPrev6DaysPaise = pace.avgPrevious6DaysPaise,
            percentDeltaVsAvg = pace.percentDeltaVsAvg,
            isUnderOrEqualAvg = pace.isUnderOrEqualAvg,
            minBalanceBufferPaise = buffer,
            pendingInboxCount = pendingActionableCount,
            health = health,
            statusHeadline = headline,
            statusMessage = message,
            suppressCelebration = suppressCelebration,
            breakdown = BalanceBreakdown(
                bankAndCashPaise = totals.bankAndCashPaise,
                cardDuePaise = totals.cardDuePaise,
                netBalancePaise = totals.netPaise,
                upcomingBills7DaysPaise = upcomingBills,
                minBalanceBufferPaise = buffer,
                finalAvailablePaise = safePaise,
                upcomingBills = upcomingBillItems
            )
        )
    }

    /** #6: Matches active Buy List items against unused/redeemed reward vouchers and card offers. */
    fun matchBuyItemsToVouchers(
        buyItems: List<BuyItemEntity>,
        cards: List<RewardCardEntity>,
        offers: List<RewardOfferEntity>,
        redemptions: List<RewardRedemptionEntity>,
        todayEpochDay: Long = DateUtils.todayEpochDay()
    ): Map<Long, BuyVoucherMatch> {
        val cardById = cards.associateBy { it.id }
        val activeOffers = offers.filter { it.isActive }
        val redemptionsByOffer = redemptions.groupBy { it.offerId }
        val out = LinkedHashMap<Long, BuyVoucherMatch>()

        for (item in buyItems) {
            if (item.done) continue
            val itemTokens = tokenize(item.name)
            val expandedItemTokens = expandBrandKeywords(item.name.lowercase(Locale.US), itemTokens)
            if (expandedItemTokens.isEmpty()) continue

            var bestScore = 0
            var bestMatch: BuyVoucherMatch? = null

            for (offer in activeOffers) {
                val card = cardById[offer.cardId] ?: continue
                val currentCycle = RewardCycleCalculator.currentCycle(offer, todayEpochDay)
                val unusedVoucher = redemptionsByOffer[offer.id].orEmpty()
                    .firstOrNull { !it.isCodeUsed && (it.codeExpiry == null || it.codeExpiry >= todayEpochDay) }
                val cycleRedemption = redemptionsByOffer[offer.id].orEmpty()
                    .firstOrNull { it.cycleKey == currentCycle.cycleKey }

                // Skip offers already redeemed & fully used in current cycle with no active unused voucher
                if (cycleRedemption != null && unusedVoucher == null) continue

                val offerText = "${offer.title} ${offer.notes} ${card.name}".lowercase(Locale.US)
                val offerTokens = tokenize(offerText)
                val overlap = expandedItemTokens.intersect(offerTokens)
                val explicitLink = item.linkedOfferId == offer.id
                if (!explicitLink && overlap.isEmpty()) continue

                var score = if (explicitLink) 50 else overlap.size * 10
                if (unusedVoucher != null) score += 15
                if (unusedVoucher?.codeExpiry != null && unusedVoucher.codeExpiry - todayEpochDay <= 7L) {
                    score += 8
                }
                if (score > bestScore) {
                    bestScore = score
                    val expiryDay = unusedVoucher?.codeExpiry
                    val daysLeft = expiryDay?.let { it - todayEpochDay }
                    val reason = when {
                        unusedVoucher != null && daysLeft != null && daysLeft <= 2L ->
                            "Unused voucher expires in ${daysLeft.coerceAtLeast(0L)}d"
                        unusedVoucher != null -> "Unused voucher in vault"
                        else -> "Eligible offer on ${card.name}"
                    }
                    bestMatch = BuyVoucherMatch(
                        buyItemId = item.id,
                        offerId = offer.id,
                        redemptionId = unusedVoucher?.id,
                        offerTitle = offer.title,
                        cardName = card.name,
                        valueInr = unusedVoucher?.valueInr ?: offer.valueInr,
                        codeExpiryEpochDay = expiryDay,
                        daysUntilExpiry = daysLeft,
                        hasSavedCode = unusedVoucher?.codeEncrypted != null,
                        matchReason = reason
                    )
                }
            }
            if (bestMatch != null) {
                out[item.id] = bestMatch
            }
        }
        return out
    }

    private fun expandBrandKeywords(lowerText: String, baseTokens: Set<String>): Set<String> {
        val result = baseTokens.toMutableSet()
        for ((brand, triggers) in MERCHANT_KEYWORDS) {
            if (triggers.any { it in lowerText }) {
                result.add(brand)
                result.addAll(triggers)
            }
        }
        return result
    }

    /** #1: Generates concise Pre-Spend "Before You Pay" Pocket Hints for Buy List items. */
    fun buildBeforeYouPayHints(
        buyItems: List<BuyItemEntity>,
        voucherMatches: Map<Long, BuyVoucherMatch>,
        cards: List<RewardCardEntity>,
        offers: List<RewardOfferEntity>,
        safeToSpendPaise: Long
    ): Map<Long, BeforeYouPayHint> {
        val defaultCreditCard = cards.firstOrNull { it.type == RewardCardType.CREDIT } ?: cards.firstOrNull()
        val offerCountsByCard = offers.filter { it.isActive }.groupingBy { it.cardId }.eachCount()
        val topPerksCard = cards.maxByOrNull { offerCountsByCard[it.id] ?: 0 } ?: defaultCreditCard

        val map = LinkedHashMap<Long, BeforeYouPayHint>()
        for (item in buyItems) {
            if (item.done) continue
            val voucher = voucherMatches[item.id]
            val recCard = voucher?.cardName ?: topPerksCard?.name
            val est = item.estimatedPricePaise
            if (voucher == null && est == null) continue

            val headline = when {
                voucher != null -> "Use ${voucher.cardName}: ${voucher.offerTitle}"
                recCard != null -> "Best card: $recCard"
                else -> "Pre-spend check"
            }
            val detailParts = buildList {
                if (voucher?.valueInr != null) add("Save ₹${voucher.valueInr}")
                if (voucher?.daysUntilExpiry != null && voucher.daysUntilExpiry in 0L..7L) {
                    add("Expires in ${voucher.daysUntilExpiry}d")
                }
                if (est != null && est > 0L) {
                    val after = safeToSpendPaise - est
                    add("Safe-to-spend after: ${MoneyUtils.formatInr(after)}")
                }
            }
            map[item.id] = BeforeYouPayHint(
                buyItemId = item.id,
                headline = headline,
                detail = detailParts.joinToString(" · ").ifBlank { voucher?.matchReason ?: "" },
                recommendedCardName = recCard,
                matchedVoucher = voucher,
                safeToSpendAfterPaise = est?.let { safeToSpendPaise - it }
            )
        }
        return map
    }

    /** #2: 72-Hour Cooling-Off timer + optional work-hours equivalent based on monthly income hint. */
    fun evaluateCooldown(
        item: BuyItemEntity,
        monthlyIncomeHintPaise: Long,
        nowMillis: Long = System.currentTimeMillis()
    ): CooldownStatus {
        val until = item.impulseWaitUntilMillis
        if (until == null || until <= 0L) {
            return CooldownStatus(
                isCoolingOff = false,
                isCompleted = false,
                remainingHours = 0L,
                remainingMinutes = 0L,
                label = "",
                workEffortLabel = computeWorkEffortLabel(item.estimatedPricePaise, monthlyIncomeHintPaise)
            )
        }
        val diff = until - nowMillis
        val workLabel = computeWorkEffortLabel(item.estimatedPricePaise, monthlyIncomeHintPaise)
        return if (diff <= 0L) {
            CooldownStatus(
                isCoolingOff = false,
                isCompleted = true,
                remainingHours = 0L,
                remainingMinutes = 0L,
                label = "72h wait complete — still want it?",
                workEffortLabel = workLabel
            )
        } else {
            val totalMins = (diff / 60_000L).coerceAtLeast(1L)
            val hrs = totalMins / 60L
            val mins = totalMins % 60L
            val lbl = if (hrs >= 1L) "${hrs}h ${mins}m cool-off left" else "${mins}m cool-off left"
            CooldownStatus(
                isCoolingOff = true,
                isCompleted = false,
                remainingHours = hrs,
                remainingMinutes = mins,
                label = lbl,
                workEffortLabel = workLabel
            )
        }
    }

    private fun computeWorkEffortLabel(pricePaise: Long?, monthlyIncomeHintPaise: Long): String? {
        if (pricePaise == null || pricePaise <= 0L || monthlyIncomeHintPaise <= 0L) return null
        val hourlyPaise = monthlyIncomeHintPaise / 176.0 // ~22 working days * 8h
        if (hourlyPaise <= 0.0) return null
        val hoursNeeded = pricePaise / hourlyPaise
        return when {
            hoursNeeded >= 16.0 -> "~${((hoursNeeded / 8.0) * 10.0).roundToInt() / 10.0} work days"
            hoursNeeded >= 1.0 -> "~${(hoursNeeded * 10.0).roundToInt() / 10.0}h of work"
            else -> "~${(hoursNeeded * 60.0).roundToInt().coerceAtLeast(5)}m of work"
        }
    }

    /** #3: Silent Subscription Creep & Renewal Radar from recurring expense history (>=2 months). */
    fun detectSubscriptionRadar(
        transactions: List<TransactionEntity>,
        todayEpochDay: Long = DateUtils.todayEpochDay()
    ): List<SubscriptionRadarItem> {
        val lookbackStart = todayEpochDay - 105L
        val expenses = transactions.filter {
            it.type.equals(TransactionType.EXPENSE, ignoreCase = true) &&
                it.dateEpochDay in lookbackStart..todayEpochDay &&
                !it.payee.isNullOrBlank()
        }
        val grouped = expenses.groupBy { normalizeMerchantKey(it.payee!!) }
        val results = mutableListOf<SubscriptionRadarItem>()

        for ((key, list) in grouped) {
            if (key.length < 3 || list.size < 2) continue
            val sorted = list.sortedBy { it.dateEpochDay }
            // Must span distinct billing intervals (18..45 days between consecutive charges)
            val distinctMonthGaps = (1 until sorted.size).map { idx ->
                sorted[idx].dateEpochDay - sorted[idx - 1].dateEpochDay
            }
            val looksMonthly = distinctMonthGaps.any { it in 18L..45L }
            if (!looksMonthly) continue

            val latest = sorted.last()
            val prev = sorted[sorted.size - 2]
            val deltaPct = if (prev.amountPaise > 0L) {
                (((latest.amountPaise - prev.amountPaise) * 100.0) / prev.amountPaise).roundToInt()
            } else 0
            val estNext = latest.dateEpochDay + 30L
            val renewalSoon = estNext in (todayEpochDay - 2L)..(todayEpochDay + 5L)
            val isHike = deltaPct >= 5

            results.add(
                SubscriptionRadarItem(
                    merchantKey = key,
                    displayName = latest.payee!!.trim(),
                    latestAmountPaise = latest.amountPaise,
                    previousAmountPaise = prev.amountPaise,
                    deltaPercent = deltaPct,
                    occurrences = sorted.size,
                    lastDateEpochDay = latest.dateEpochDay,
                    estimatedNextEpochDay = estNext,
                    isPriceHike = isHike,
                    isRenewalSoon = renewalSoon
                )
            )
        }
        return results.sortedWith(
            compareByDescending<SubscriptionRadarItem> { it.isPriceHike }
                .thenByDescending { it.isRenewalSoon }
                .thenByDescending { it.latestAmountPaise }
        )
    }

    private fun normalizeMerchantKey(raw: String): String =
        raw.lowercase(Locale.US)
            .replace(Regex("[^a-z0-9]"), "")
            .take(24)

    /** #5: Ghost Money Tracker — ranks overdue lent balances with gentle Hinglish copy & payday priority (1st–5th). */
    fun computeGhostMoney(
        people: List<PersonEntity>,
        ledgerEntries: List<LedgerEntryEntity>,
        todayEpochDay: Long = DateUtils.todayEpochDay()
    ): List<GhostMoneyItem> {
        val balances = LedgerCalculator.computePersonBalances(people, ledgerEntries)
        val dayOfMonth = DateUtils.epochDayToYmd(todayEpochDay).third
        val isPaydayWindow = dayOfMonth in 1..5
        val byPerson = ledgerEntries.groupBy { it.personId }

        val items = mutableListOf<GhostMoneyItem>()
        for (p in people) {
            val owed = balances[p.id] ?: 0L
            if (owed <= 0L) continue
            val entries = byPerson[p.id].orEmpty().sortedBy { it.dateEpochDay }
            val lastSettlementOrStart = entries.lastOrNull {
                it.kind == LedgerKind.REPAY_RECEIVED || it.kind == LedgerKind.LEND
            }?.dateEpochDay ?: todayEpochDay
            val oldestLend = entries.firstOrNull { it.kind == LedgerKind.LEND }?.dateEpochDay ?: lastSettlementOrStart
            val daysOpen = (todayEpochDay - oldestLend).coerceAtLeast(0L)
            if (daysOpen < 14L && !isPaydayWindow) continue

            val amtText = MoneyUtils.formatInr(owed)
            val msg = "Hey ${p.name.substringBefore(' ')}! Gentle reminder — $amtText from earlier is pending whenever convenient. Koi jaldi nahi, bas checking in!"
            items.add(
                GhostMoneyItem(
                    person = p,
                    netOwedToMePaise = owed,
                    oldestOpenEpochDay = oldestLend,
                    daysOpen = daysOpen,
                    isPaydayPriority = isPaydayWindow,
                    gentleHinglishMessage = msg
                )
            )
        }
        return items.sortedWith(
            compareByDescending<GhostMoneyItem> { it.daysOpen >= 21L }
                .thenByDescending { it.netOwedToMePaise }
        )
    }

    /** #8: Matches incoming credits / repayments against people who currently owe the user money. */
    fun findAutoOffsetCandidates(
        payeeOrNote: String?,
        amountPaise: Long?,
        people: List<PersonEntity>,
        ledgerEntries: List<LedgerEntryEntity>
    ): List<AutoOffsetCandidate> {
        if (amountPaise == null || amountPaise <= 0L) return emptyList()
        val balances = LedgerCalculator.computePersonBalances(people, ledgerEntries)
        val cleanText = payeeOrNote.orEmpty().trim().lowercase(Locale.US)
        val positivePeople = people.filter { (balances[it.id] ?: 0L) > 0L }
        if (positivePeople.isEmpty()) return emptyList()

        val matches = positivePeople.mapNotNull { person ->
            val owed = balances[person.id] ?: 0L
            val tokens = (listOf(person.name) + person.aliases.split(","))
                .map { it.trim().lowercase(Locale.US) }
                .filter { it.length >= 3 }
            val nameHit = cleanText.isNotEmpty() && tokens.any { tok ->
                tok in cleanText || cleanText.split(Regex("\\s+")).any { word ->
                    word.length >= 3 && (tok.startsWith(word) || word.startsWith(tok))
                }
            }
            val exactAmountHit = owed == amountPaise || (amountPaise <= owed && amountPaise >= owed / 4)
            if (!nameHit && owed != amountPaise) return@mapNotNull null

            AutoOffsetCandidate(
                personId = person.id,
                personName = person.name,
                currentOwedToMePaise = owed,
                incomingAmountPaise = amountPaise,
                resultingBalancePaise = owed - amountPaise
            )
        }
        return matches.sortedByDescending { abs(it.resultingBalancePaise) == 0L }
    }

    /** #10: Matches an expense draft against active Buy List items for 1-tap "Also tick off ...". */
    fun findMatchingBuyItemForExpense(
        payeeOrNote: String?,
        buyItems: List<BuyItemEntity>
    ): BuyMatchCandidate? {
        val textTokens = tokenize(payeeOrNote.orEmpty())
        if (textTokens.isEmpty()) return null
        return buyItems
            .asSequence()
            .filter { !it.done }
            .mapNotNull { item ->
                val itemTokens = tokenize(item.name)
                val score = textTokens.intersect(itemTokens).size
                if (score > 0) BuyMatchCandidate(item, score) else null
            }
            .maxByOrNull { it.score }
    }

    /** #9: Links cards with unredeemed offers to total planned Buy List spends. */
    fun computeCardMilestoneHints(
        cards: List<RewardCardEntity>,
        offers: List<RewardOfferEntity>,
        redemptions: List<RewardRedemptionEntity>,
        buyItems: List<BuyItemEntity>,
        todayEpochDay: Long = DateUtils.todayEpochDay()
    ): List<CardMilestoneHint> {
        val plannedTotal = buyItems.filter { !it.done }.sumOf { it.estimatedPricePaise ?: 0L }
        val redeemedKeys = redemptions.map { it.offerId to it.cycleKey }.toSet()

        return cards.mapNotNull { card ->
            val cardOffers = offers.filter { it.cardId == card.id && it.isActive }
            val unredeemed = cardOffers.filter { offer ->
                val key = RewardCycleCalculator.currentCycle(offer, todayEpochDay).cycleKey
                (offer.id to key) !in redeemedKeys
            }
            if (unredeemed.isEmpty()) return@mapNotNull null
            val unredeemedValue = unredeemed.sumOf { it.valueInr ?: 0L }
            val hint = buildString {
                append("${unredeemed.size} active perk${if (unredeemed.size == 1) "" else "s"} ready")
                if (unredeemedValue > 0L) append(" (₹$unredeemedValue)")
                if (plannedTotal > 0L) append(" · matches ${MoneyUtils.formatInr(plannedTotal)} planned buys")
            }
            CardMilestoneHint(
                card = card,
                availableOfferCount = unredeemed.size,
                availableValueInr = unredeemedValue,
                plannedBuyTotalPaise = plannedTotal,
                hintText = hint
            )
        }
    }

    /** #15: Expiry Rescue 3-tier countdown ladder (7d quiet, 48h buy match, 24h urgent + gift friend). */
    fun computeExpiryRescueItems(
        offers: List<RewardOfferEntity>,
        cards: List<RewardCardEntity>,
        redemptions: List<RewardRedemptionEntity>,
        voucherMatches: Map<Long, BuyVoucherMatch>,
        buyItems: List<BuyItemEntity>,
        todayEpochDay: Long = DateUtils.todayEpochDay()
    ): List<ExpiryRescueItem> {
        val offerMap = offers.associateBy { it.id }
        val cardMap = cards.associateBy { it.id }
        val buyByOfferId = voucherMatches.values.associateBy { it.offerId }
        val buyMap = buyItems.associateBy { it.id }

        return redemptions
            .asSequence()
            .filter { !it.isCodeUsed && it.codeExpiry != null && it.codeExpiry >= todayEpochDay }
            .mapNotNull { rem ->
                val daysLeft = rem.codeExpiry!! - todayEpochDay
                if (daysLeft > 7L) return@mapNotNull null
                val offer = offerMap[rem.offerId] ?: return@mapNotNull null
                val card = cardMap[offer.cardId]
                val matchedBuyName = buyByOfferId[offer.id]?.buyItemId?.let { buyMap[it]?.name }
                val tier = when {
                    daysLeft <= 1L -> ExpiryUrgencyTier.URGENT_24H
                    daysLeft <= 2L || matchedBuyName != null -> ExpiryUrgencyTier.MATCH_BUY_48H
                    else -> ExpiryUrgencyTier.QUIET_7D
                }
                ExpiryRescueItem(
                    offer = offer,
                    card = card,
                    redemption = rem,
                    daysLeft = daysLeft,
                    tier = tier,
                    matchedBuyName = matchedBuyName
                )
            }
            .sortedBy { it.daysLeft }
            .toList()
    }

    /** #4: Salary-Day Reset trigger when recent large income (>= ₹10,000) hasn't been triaged yet. */
    fun findSalaryResetCandidate(
        transactions: List<TransactionEntity>,
        accounts: List<AccountEntity>,
        accountBalances: Map<Long, Long>,
        activeBudgetCount: Int,
        lastSalaryPromptEpochDay: Long,
        todayEpochDay: Long = DateUtils.todayEpochDay()
    ): SalaryResetCandidate? {
        val windowStart = todayEpochDay - 5L
        val largeCredit = transactions
            .filter {
                it.type.equals(TransactionType.INCOME, ignoreCase = true) &&
                    it.dateEpochDay in windowStart..todayEpochDay &&
                    it.amountPaise >= 1_000_000L && // ₹10,000+
                    it.dateEpochDay > lastSalaryPromptEpochDay
            }
            .maxByOrNull { it.dateEpochDay * 1_000_000_000L + it.amountPaise }
            ?: return null

        val cardDue = LedgerCalculator.computeAccountTotalsBreakdown(accounts, accountBalances).cardDuePaise
        return SalaryResetCandidate(
            transaction = largeCredit,
            cardDuePaise = cardDue,
            activeBudgetCount = activeBudgetCount
        )
    }

    /** #17: Weekly "Sunday 60-Second Reset" summary. */
    fun buildWeeklyResetSummary(
        pendingInboxCount: Int,
        people: List<PersonEntity>,
        ledgerEntries: List<LedgerEntryEntity>,
        offers: List<RewardOfferEntity>,
        redemptions: List<RewardRedemptionEntity>,
        todos: List<TodoEntity>,
        reminders: List<ReminderEntity>,
        transactions: List<TransactionEntity>,
        todayEpochDay: Long = DateUtils.todayEpochDay()
    ): WeeklyResetSummary {
        val balances = LedgerCalculator.computePersonBalances(people, ledgerEntries)
        val owedToMe = balances.values.filter { it > 0L }.sum()
        val redeemedKeys = redemptions.map { it.offerId to it.cycleKey }.toSet()
        val unredeemedInr = offers.filter { it.isActive }.sumOf { o ->
            val key = RewardCycleCalculator.currentCycle(o, todayEpochDay).cycleKey
            if ((o.id to key) !in redeemedKeys) (o.valueInr ?: 0L) else 0L
        }
        val overdueTasks = todos.count { !it.done && it.dueEpochDay != null && it.dueEpochDay < todayEpochDay } +
            reminders.count { !it.done && it.epochDay < todayEpochDay }
        val spent7d = LedgerCalculator.summarizeTransactionsForRange(
            transactions,
            todayEpochDay - 6L,
            todayEpochDay
        ).spentPaise

        return WeeklyResetSummary(
            pendingInboxCount = pendingInboxCount,
            unsettledOwedToMePaise = owedToMe,
            unredeemedPerksInr = unredeemedInr,
            overdueTasksCount = overdueTasks,
            spentLast7DaysPaise = spent7d
        )
    }

    /** Computes at most 2 highest-priority, non-dismissed actionable nudges for Home. */
    fun computeSmartNudges(
        pendingInboxCount: Int,
        expiryRescues: List<ExpiryRescueItem>,
        ghostMoney: List<GhostMoneyItem>,
        subscriptionRadar: List<SubscriptionRadarItem>,
        salaryReset: SalaryResetCandidate?,
        buyItems: List<BuyItemEntity>,
        lastWeeklyResetEpochDay: Long,
        dismissedNudgesJson: String,
        todayEpochDay: Long = DateUtils.todayEpochDay(),
        nowMillis: Long = System.currentTimeMillis()
    ): List<SmartNudge> {
        val dismissedMap = parseDismissedNudges(dismissedNudgesJson)
        val candidates = mutableListOf<SmartNudge>()

        if (salaryReset != null) {
            candidates.add(
                SmartNudge(
                    id = "salary_reset_${salaryReset.transaction.id}",
                    kind = SmartNudgeKind.SALARY_RESET,
                    title = "Salary credited · ${MoneyUtils.formatInr(salaryReset.transaction.amountPaise)}",
                    subtitle = if (salaryReset.cardDuePaise > 0L) {
                        "Settle ${MoneyUtils.formatInr(salaryReset.cardDuePaise)} card due & confirm budgets in 3 steps"
                    } else {
                        "Quick 3-step monthly reset for bills & savings"
                    },
                    ctaLabel = "3-step reset",
                    priority = 100,
                    relatedId = salaryReset.transaction.id
                )
            )
        }

        expiryRescues.firstOrNull()?.let { rescue ->
            val daysLabel = when (rescue.daysLeft) {
                0L -> "today"
                1L -> "tomorrow"
                else -> "in ${rescue.daysLeft} days"
            }
            val sub = buildString {
                append(rescue.card?.name ?: "Card")
                rescue.redemption.valueInr?.let { append(" · ₹$it") }
                rescue.matchedBuyName?.let { append(" · matches \"$it\"") }
            }
            candidates.add(
                SmartNudge(
                    id = "expiry_${rescue.redemption.id}",
                    kind = SmartNudgeKind.EXPIRY_RESCUE,
                    title = "${rescue.offer.title} expires $daysLabel",
                    subtitle = sub,
                    ctaLabel = if (rescue.tier == ExpiryUrgencyTier.URGENT_24H) "Rescue / Gift" else "Open perk",
                    priority = if (rescue.tier == ExpiryUrgencyTier.URGENT_24H) 96 else 84,
                    relatedId = rescue.offer.id
                )
            )
        }

        if (pendingInboxCount > 0) {
            candidates.add(
                SmartNudge(
                    id = "inbox_ready",
                    kind = SmartNudgeKind.SMS_INBOX_READY,
                    title = "$pendingInboxCount draft${if (pendingInboxCount == 1) "" else "s"} ready to confirm",
                    subtitle = "Quick 1-card focus review from SMS & voice",
                    ctaLabel = "Review",
                    priority = 90,
                    dismissible = false
                )
            )
        }

        val readyCooldown = buyItems.firstOrNull {
            !it.done && it.impulseWaitUntilMillis != null && it.impulseWaitUntilMillis <= nowMillis
        }
        if (readyCooldown != null) {
            candidates.add(
                SmartNudge(
                    id = "cooldown_${readyCooldown.id}",
                    kind = SmartNudgeKind.COOLING_OFF_READY,
                    title = "72h cool-off done: ${readyCooldown.name}",
                    subtitle = "Decide calmly — buy now or skip & save",
                    ctaLabel = "Decide",
                    priority = 82,
                    relatedId = readyCooldown.id
                )
            )
        }

        ghostMoney.firstOrNull()?.let { ghost ->
            val tag = if (ghost.isPaydayPriority) "Payday week · " else "${ghost.daysOpen}d open · "
            candidates.add(
                SmartNudge(
                    id = "ghost_${ghost.person.id}",
                    kind = SmartNudgeKind.GHOST_MONEY_PAYDAY,
                    title = "${ghost.person.name} owes ${MoneyUtils.formatInr(ghost.netOwedToMePaise)}",
                    subtitle = "${tag}Tap to send a gentle Hinglish check-in",
                    ctaLabel = "Ping",
                    priority = if (ghost.isPaydayPriority) 86 else 70,
                    relatedId = ghost.person.id
                )
            )
        }

        subscriptionRadar.firstOrNull { it.isPriceHike || it.isRenewalSoon }?.let { sub ->
            val subtitle = if (sub.isPriceHike && sub.previousAmountPaise != null) {
                "Up ${sub.deltaPercent}% from ${MoneyUtils.formatInr(sub.previousAmountPaise)} to ${MoneyUtils.formatInr(sub.latestAmountPaise)}"
            } else {
                "Est. renewal around ${DateUtils.formatShortDate(sub.estimatedNextEpochDay)} (${MoneyUtils.formatInr(sub.latestAmountPaise)})"
            }
            candidates.add(
                SmartNudge(
                    id = "sub_${sub.merchantKey}_${sub.lastDateEpochDay}",
                    kind = SmartNudgeKind.SUBSCRIPTION_RADAR,
                    title = "${sub.displayName} recurring check",
                    subtitle = subtitle,
                    ctaLabel = "Inspect",
                    priority = if (sub.isPriceHike) 80 else 65
                )
            )
        }

        val isSunday = DateUtils.dayOfWeekFullName(todayEpochDay).equals("Sunday", ignoreCase = true)
        if ((isSunday || todayEpochDay - lastWeeklyResetEpochDay >= 7L) &&
            todayEpochDay != lastWeeklyResetEpochDay
        ) {
            candidates.add(
                SmartNudge(
                    id = "weekly_reset_${todayEpochDay / 7L}",
                    kind = SmartNudgeKind.WEEKLY_RESET,
                    title = "Sunday 60-Second Reset",
                    subtitle = "Clear inbox, review dues, and check unused perks",
                    ctaLabel = "Start",
                    priority = if (isSunday) 85 else 60
                )
            )
        }

        return candidates
            .filter { cand ->
                val dismissedDay = dismissedMap[cand.id]
                dismissedDay == null || (todayEpochDay - dismissedDay) >= 7L
            }
            .sortedByDescending { it.priority }
            .take(2)
    }

    fun recordDismissedNudgeJson(existingJson: String, nudgeId: String, todayEpochDay: Long): String {
        val map = parseDismissedNudges(existingJson).toMutableMap()
        map[nudgeId] = todayEpochDay
        // Keep last 40 entries bounded
        val trimmed = map.entries
            .sortedByDescending { it.value }
            .take(40)
        return JSONObject().apply {
            trimmed.forEach { (k, v) -> put(k, v) }
        }.toString()
    }

    private fun parseDismissedNudges(json: String): Map<String, Long> {
        if (json.isBlank()) return emptyMap()
        return runCatching {
            val obj = JSONObject(json)
            val out = HashMap<String, Long>()
            obj.keys().forEach { key ->
                val day = obj.optLong(key, -1L)
                if (day >= 0L) out[key] = day
            }
            out
        }.getOrDefault(emptyMap())
    }

    /** #11: Extracts a human-readable product title / store hint from shared URLs (Amazon, Flipkart, Myntra, etc.). */
    fun extractProductHintFromShareText(rawSharedText: String): String {
        val clean = rawSharedText.trim()
        if (clean.isEmpty()) return ""
        val urlMatch = Regex("https?://\\S+", RegexOption.IGNORE_CASE).find(clean)
        val url = urlMatch?.value
        val nonUrlPart = clean.replace(Regex("https?://\\S+", RegexOption.IGNORE_CASE), " ")
            .replace(Regex("\\s+"), " ")
            .trim()

        val slugHint = url?.let { rawUrl ->
            val lower = rawUrl.lowercase(Locale.US)
            val store = when {
                "amazon." in lower || "amzn." in lower -> "Amazon"
                "flipkart." in lower || "fkrt." in lower -> "Flipkart"
                "myntra." in lower -> "Myntra"
                "ajio." in lower -> "Ajio"
                "nykaa." in lower -> "Nykaa"
                else -> null
            }
            val segments = rawUrl.substringAfter("://").substringBefore("?").split('/')
                .filter { seg ->
                    seg.length >= 6 &&
                        !seg.startsWith("dp", ignoreCase = true) &&
                        !seg.equals("product", ignoreCase = true) &&
                        !seg.equals("buy", ignoreCase = true) &&
                        seg.count { it.isLetter() } >= 4 &&
                        !seg.contains('.')
                }
            val bestSlug = segments.maxByOrNull { it.count { ch -> ch == '-' } * 10 + it.length }
                ?.replace('-', ' ')
                ?.replace('_', ' ')
                ?.trim()
                ?.take(60)
            listOfNotNull(
                bestSlug?.takeIf { it.isNotBlank() },
                store
            ).joinToString(" · ")
        }.orEmpty()

        return when {
            nonUrlPart.length >= 4 -> {
                if (slugHint.isNotBlank() && slugHint.lowercase() !in nonUrlPart.lowercase()) {
                    "buy $nonUrlPart ($slugHint)"
                } else {
                    "buy $nonUrlPart"
                }
            }
            slugHint.isNotBlank() -> "buy $slugHint"
            else -> clean
        }
    }

    /** Computes buy-list unified Today list score & filter categories. */
    fun formatDueBadge(buy: BuyItemEntity, todayEpochDay: Long): String = when (buy.dueType) {
        BuyDueType.TODAY -> "Today"
        BuyDueType.WEEK -> "This week"
        BuyDueType.MONTH -> "This month"
        BuyDueType.DATE -> buy.dueEpochDay?.let { DateUtils.formatRelativeDay(it, todayEpochDay) } ?: "Scheduled"
        else -> "Anytime"
    }
}
