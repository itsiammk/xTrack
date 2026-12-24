package com.example.domain

import android.content.Context
import android.graphics.Bitmap
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.room.InvalidationTracker
import androidx.room.withTransaction
import com.example.XTrackApp
import com.example.ai.CommandJsonCodec
import com.example.ai.CommandParser
import com.example.ai.CommandType
import com.example.ai.ContextAccount
import com.example.ai.ContextCategory
import com.example.ai.ContextPerson
import com.example.ai.ContextRecentEntry
import com.example.ai.ContextRewardOffer
import com.example.ai.ParseInput
import com.example.ai.ParseResult
import com.example.ai.PromptSanitizer
import com.example.ai.ProposedCommand
import com.example.data.local.InboxInputType
import com.example.data.local.InboxItemEntity
import com.example.data.local.InboxStatus
import com.example.data.local.LedgerKind
import com.example.data.local.ParseErrorCode
import com.example.data.local.XTrackDatabase
import com.example.data.prefs.PreferencesRepository
import com.example.domain.util.DateUtils
import com.example.domain.util.MoneyUtils
import com.example.platform.ConnectivityMonitor
import com.example.platform.NotificationHelper
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.abs

private data class CachedParseContext(
    val dbVersion: Long,
    val accounts: List<ContextAccount>,
    val categories: List<ContextCategory>,
    val people: List<ContextPerson>,
    val last5Confirmed: List<ContextRecentEntry>,
    val rewardOffers: List<ContextRewardOffer>
)

class InboxPipeline(
    private val context: Context,
    private val db: XTrackDatabase,
    private val prefs: PreferencesRepository,
    private val parser: CommandParser,
    private val connectivity: ConnectivityMonitor,
    private val notifications: NotificationHelper
) {
    @Volatile
    var lastParseErrorMessage: String? = null
        private set

    private val itemParseMutexes = ConcurrentHashMap<Long, Mutex>()
    private val retryAllMutex = Mutex()
    private val recurringMutex = Mutex()
    private val contextCacheMutex = Mutex()
    private val contextDbVersion = AtomicLong(1L)

    @Volatile
    private var cachedParseContext: CachedParseContext? = null

    init {
        db.invalidationTracker.addObserver(
            object : InvalidationTracker.Observer(
                "accounts",
                "categories",
                "people",
                "ledger_entries",
                "transactions",
                "reward_accounts",
                "reward_cards",
                "reward_offers"
            ) {
                override fun onInvalidated(tables: Set<String>) {
                    contextDbVersion.incrementAndGet()
                }
            }
        )
    }

    private fun mutexForItem(itemId: Long): Mutex =
        itemParseMutexes.computeIfAbsent(itemId) { Mutex() }

    /**
     * INBOX FIRST: saves raw input as UNPARSED immediately before any AI call.
     */
    suspend fun capture(rawText: String, inputType: String): InboxItemEntity {
        val clean = rawText.trim()
        val now = System.currentTimeMillis()
        val entity = InboxItemEntity(
            rawText = clean,
            inputType = inputType,
            status = InboxStatus.UNPARSED,
            errorCode = if (connectivity.checkOnlineNow()) null else ParseErrorCode.OFFLINE,
            createdAt = now,
            updatedAt = now
        )
        val id = db.inboxDao().insert(entity)
        val saved = entity.copy(id = id)
        if (!connectivity.checkOnlineNow()) {
            scheduleRetryWorker(isQuotaBackoff = false)
        }
        return saved
    }

    /**
     * Builds a bounded, privacy-safe ParseInput (top 50 people, last 5 recent entries via SQL LIMIT,
     * and active reward offers metadata only — NEVER any coupon codes).
     * DB collections are memoized via Room [InvalidationTracker] so burst parses skip all DAO reads.
     */
    private suspend fun buildParseInput(rawText: String): ParseInput {
        val currentPrefs = prefs.getCurrent()
        DateUtils.setTimeZoneId(currentPrefs.timeZoneMode.zoneId)
        val appTz = DateUtils.appTimeZone()
        val cal = Calendar.getInstance(appTz)
        val todayIso = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { timeZone = appTz }.format(cal.time)
        val weekday = SimpleDateFormat("EEEE", Locale.US).apply { timeZone = appTz }.format(cal.time)
        val currentTime24h = SimpleDateFormat("HH:mm", Locale.US).apply { timeZone = appTz }.format(cal.time)
        val habits = prefs.getHabits()

        val dbCtx = getOrBuildParseContext()

        return ParseInput(
            text = PromptSanitizer.sanitizeText(rawText),
            todayIsoDate = todayIso,
            weekday = weekday,
            currentTime24h = currentTime24h,
            timezone = appTz.id,
            accounts = dbCtx.accounts,
            categories = dbCtx.categories,
            people = dbCtx.people,
            habits = habits,
            last5Confirmed = dbCtx.last5Confirmed,
            rewardOffers = dbCtx.rewardOffers
        )
    }

    private suspend fun getOrBuildParseContext(): CachedParseContext {
        val currentVer = contextDbVersion.get()
        cachedParseContext?.let { existing ->
            if (existing.dbVersion == currentVer) return existing
        }
        return contextCacheMutex.withLock {
            val verBefore = contextDbVersion.get()
            cachedParseContext?.let { existing ->
                if (existing.dbVersion == verBefore) return@withLock existing
            }

            val allAccounts = db.accountDao().getAll()
            val accountsById = allAccounts.associateBy { it.id }
            val activeAccounts = allAccounts.filter { !it.archived }.map { ContextAccount(it.name, it.type) }

            val allCategories = db.categoryDao().getAll()
            val categoriesById = allCategories.associateBy { it.id }
            val contextCategories = allCategories.map { ContextCategory(it.name, it.kind) }

            val allPeople = db.personDao().getAll()
            val peopleById = allPeople.associateBy { it.id }
            val personBalPaise = db.ledgerEntryDao()
                .getPersonNetBalances()
                .associate { it.personId to it.netPaise }
            val contextPeople = allPeople
                .sortedByDescending { abs(personBalPaise[it.id] ?: 0L) }
                .take(50)
                .map { p ->
                    ContextPerson(
                        name = PromptSanitizer.sanitizeField(p.name) ?: p.name,
                        aliases = PromptSanitizer.sanitizeField(p.aliases).orEmpty(),
                        balanceRupees = (personBalPaise[p.id] ?: 0L) / 100.0
                    )
                }

            val recentTx = db.transactionDao().getRecent(5).map { tx ->
                tx.createdAt to ContextRecentEntry(
                    type = tx.type.lowercase(),
                    amountRupees = tx.amountPaise / 100.0,
                    account = PromptSanitizer.sanitizeField(accountsById[tx.accountId]?.name),
                    category = PromptSanitizer.sanitizeField(categoriesById[tx.categoryId]?.name),
                    person = PromptSanitizer.sanitizeField(peopleById[tx.personId]?.name),
                    payee = PromptSanitizer.sanitizeField(tx.payee),
                    note = PromptSanitizer.sanitizeField(tx.note),
                    date = DateUtils.formatIsoDate(tx.dateEpochDay)
                )
            }
            val recentLedger = db.ledgerEntryDao().getRecent(5).map { le ->
                val kindName = when (le.kind) {
                    LedgerKind.LEND -> CommandType.LEND
                    LedgerKind.BORROW -> CommandType.BORROW
                    LedgerKind.REPAY_RECEIVED -> CommandType.REPAYMENT_RECEIVED
                    else -> CommandType.REPAYMENT_PAID
                }
                le.createdAt to ContextRecentEntry(
                    type = kindName,
                    amountRupees = le.amountPaise / 100.0,
                    account = PromptSanitizer.sanitizeField(accountsById[le.accountId]?.name),
                    category = null,
                    person = PromptSanitizer.sanitizeField(peopleById[le.personId]?.name),
                    payee = null,
                    note = PromptSanitizer.sanitizeField(le.note),
                    date = DateUtils.formatIsoDate(le.dateEpochDay)
                )
            }
            val last5Confirmed = (recentTx + recentLedger)
                .sortedByDescending { it.first }
                .take(5)
                .map { it.second }

            val rewardAccounts = db.rewardDao().getAccounts().associateBy { it.id }
            val rewardCards = db.rewardDao().getCards().associateBy { it.id }
            val contextRewardOffers = db.rewardDao().getActiveOffers().take(40).mapNotNull { offer ->
                val card = rewardCards[offer.cardId] ?: return@mapNotNull null
                val accName = rewardAccounts[card.accountId]?.name ?: "Rewards"
                ContextRewardOffer(
                    offerId = offer.id,
                    accountName = PromptSanitizer.sanitizeField(accName) ?: accName,
                    cardName = PromptSanitizer.sanitizeField(card.name) ?: card.name,
                    title = PromptSanitizer.sanitizeField(offer.title) ?: offer.title,
                    valueInr = offer.valueInr
                )
            }

            CachedParseContext(
                dbVersion = verBefore,
                accounts = activeAccounts,
                categories = contextCategories,
                people = contextPeople,
                last5Confirmed = last5Confirmed,
                rewardOffers = contextRewardOffers
            ).also {
                cachedParseContext = it
            }
        }
    }

    /**
     * Runs CommandParser on a single InboxItem, updating its state machine safely.
     * Never throws; returns the updated InboxItemEntity.
     */
    suspend fun parseItem(itemId: Long): InboxItemEntity? = mutexForItem(itemId).withLock {
        val current = db.inboxDao().getById(itemId) ?: return@withLock null
        if (current.status == InboxStatus.READY_TO_REVIEW || current.status == InboxStatus.CONFIRMED) {
            return@withLock current
        }
        if (prefs.getCurrent().offlineOnlyMode) {
            val offline = current.copy(
                status = InboxStatus.FAILED,
                errorCode = ParseErrorCode.OFFLINE,
                updatedAt = System.currentTimeMillis()
            )
            db.inboxDao().update(offline)
            lastParseErrorMessage = "Offline-only AI mode is enabled in Settings."
            return@withLock offline
        }
        if (!connectivity.checkOnlineNow()) {
            val offline = current.copy(
                status = InboxStatus.UNPARSED,
                errorCode = ParseErrorCode.OFFLINE,
                updatedAt = System.currentTimeMillis()
            )
            db.inboxDao().update(offline)
            scheduleRetryWorker(isQuotaBackoff = false)
            return@withLock offline
        }

        val parsing = current.copy(
            status = InboxStatus.PARSING,
            errorCode = null,
            updatedAt = System.currentTimeMillis()
        )
        db.inboxDao().update(parsing)

        val parseInput = buildParseInput(current.rawText)
        val result = parser.parse(parseInput)
        return@withLock applyParseResult(current, parsing, result)
    }

    /**
     * Runs multimodal vision parsing on an attached receipt, bill, UPI screenshot, or voucher image.
     */
    suspend fun parseImageItem(itemId: Long, bitmap: Bitmap): InboxItemEntity? = mutexForItem(itemId).withLock {
        val current = db.inboxDao().getById(itemId) ?: return@withLock null
        if (current.status == InboxStatus.READY_TO_REVIEW || current.status == InboxStatus.CONFIRMED) {
            return@withLock current
        }
        if (prefs.getCurrent().offlineOnlyMode) {
            val offline = current.copy(
                status = InboxStatus.FAILED,
                errorCode = ParseErrorCode.OFFLINE,
                updatedAt = System.currentTimeMillis()
            )
            db.inboxDao().update(offline)
            lastParseErrorMessage = "Offline-only AI mode is enabled in Settings."
            return@withLock offline
        }
        if (!connectivity.checkOnlineNow()) {
            val offline = current.copy(
                status = InboxStatus.FAILED,
                errorCode = ParseErrorCode.OFFLINE,
                updatedAt = System.currentTimeMillis()
            )
            db.inboxDao().update(offline)
            lastParseErrorMessage = "You are offline. Connect to the internet to scan receipts."
            return@withLock offline
        }

        val parsing = current.copy(
            status = InboxStatus.PARSING,
            errorCode = null,
            updatedAt = System.currentTimeMillis()
        )
        db.inboxDao().update(parsing)

        val parseInput = buildParseInput(current.rawText)
        val result = parser.parseImage(bitmap, parseInput)
        return@withLock applyParseResult(current, parsing, result, allowBackgroundRetry = false)
    }

    private suspend fun applyParseResult(
        original: InboxItemEntity,
        parsing: InboxItemEntity,
        result: ParseResult,
        allowBackgroundRetry: Boolean = true
    ): InboxItemEntity {
        return when (result) {
            is ParseResult.Success -> {
                lastParseErrorMessage = null
                val ready = parsing.copy(
                    status = InboxStatus.READY_TO_REVIEW,
                    errorCode = null,
                    parsedJson = result.normalizedJson,
                    updatedAt = System.currentTimeMillis()
                )
                db.inboxDao().update(ready)
                ready
            }

            is ParseResult.Failure -> {
                lastParseErrorMessage = result.message
                val nextAttempts = original.attempts + 1
                val newStatus = if (!allowBackgroundRetry || !result.retryable || nextAttempts >= 5) {
                    InboxStatus.FAILED
                } else {
                    InboxStatus.UNPARSED
                }
                val failed = parsing.copy(
                    status = newStatus,
                    errorCode = result.code,
                    attempts = nextAttempts,
                    updatedAt = System.currentTimeMillis()
                )
                db.inboxDao().update(failed)
                if (allowBackgroundRetry && newStatus == InboxStatus.UNPARSED && result.retryable) {
                    scheduleRetryWorker(isQuotaBackoff = result.code == ParseErrorCode.QUOTA)
                }
                failed
            }
        }
    }

    /** Retries all UNPARSED waiting items (first recovering any stale PARSING items). Returns ready count. */
    suspend fun retryAllWaiting(fromBackground: Boolean): Int = retryAllMutex.withLock {
        val now = System.currentTimeMillis()
        db.inboxDao().resetStaleParsing(staleBeforeMillis = now - 120_000L, nowMillis = now)
        if (!connectivity.checkOnlineNow()) return@withLock 0
        val waiting = db.inboxDao().getUnparsed()
        var readyCount = 0
        for (item in waiting) {
            val updated = parseItem(item.id)
            if (updated?.status == InboxStatus.READY_TO_REVIEW) {
                readyCount++
            } else if (updated?.errorCode == ParseErrorCode.QUOTA) {
                break // stop hammering quota
            }
        }
        if (fromBackground && readyCount > 0) {
            notifications.showInboxReadyNotification(readyCount)
        }
        readyCount
    }

    /** Evaluates monthly category budgets and fires 80% / 100% alerts once per month. */
    suspend fun evaluateBudgets(categoryIds: Set<Long>, touchedEpochDays: Set<Long> = emptySet()) {
        val userPrefs = prefs.getCurrent()
        if (!userPrefs.budgetAlertsEnabled) return
        val today = DateUtils.todayEpochDay()
        val monthStart = DateUtils.startOfMonth(today)
        val monthEnd = DateUtils.endOfMonth(today)
        if (touchedEpochDays.isNotEmpty() && touchedEpochDays.none { it in monthStart..monthEnd }) {
            return
        }
        val monthKey = DateUtils.formatMonthKey(today)

        val targetIds = if (categoryIds.isEmpty()) {
            db.budgetDao().getAll().map { it.categoryId }.toSet()
        } else {
            categoryIds
        }

        for (catId in targetIds) {
            val budget = db.budgetDao().getForCategory(catId) ?: continue
            if (budget.monthlyLimitPaise <= 0L) continue
            val spent = db.transactionDao().sumExpenseForCategoryInRange(catId, monthStart, monthEnd)
            val pct = ((spent * 100L) / budget.monthlyLimitPaise).toInt()
            val alreadyNotified = prefs.getBudgetNotifiedLevel(catId, monthKey)
            val categoryName = db.categoryDao().getById(catId)?.name ?: "Category"

            if (pct >= 100 && alreadyNotified < 100) {
                notifications.showBudgetNotification(
                    categoryId = catId,
                    categoryName = categoryName,
                    percentUsed = pct,
                    spentText = MoneyUtils.formatInr(spent),
                    limitText = MoneyUtils.formatInr(budget.monthlyLimitPaise)
                )
                prefs.setBudgetNotifiedLevel(catId, monthKey, 100)
            } else if (pct >= 80 && alreadyNotified < 80) {
                notifications.showBudgetNotification(
                    categoryId = catId,
                    categoryName = categoryName,
                    percentUsed = pct,
                    spentText = MoneyUtils.formatInr(spent),
                    limitText = MoneyUtils.formatInr(budget.monthlyLimitPaise)
                )
                prefs.setBudgetNotifiedLevel(catId, monthKey, 80)
            }
        }
    }

    /**
     * Checks active recurring rules that are due today or earlier, catching up across any
     * missed periods (up to 24 cycles) without duplicating drafts.
     * NEVER silently creates transactions: creates READY_TO_REVIEW Inbox drafts for confirmation.
     */
    suspend fun processDueRecurringRules(): Int = recurringMutex.withLock {
        val today = DateUtils.todayEpochDay()
        val createdDrafts = db.withTransaction {
            val dueRules = db.recurringRuleDao().getDueRules(today)
            if (dueRules.isEmpty()) return@withTransaction 0

            val accounts = db.accountDao().getAll().associateBy { it.id }
            val categories = db.categoryDao().getAll().associateBy { it.id }
            val existingDraftRaw = db.inboxDao().getActiveRawTexts().toMutableSet()
            var created = 0

            for (rule in dueRules) {
                val accName = accounts[rule.accountId]?.name
                val catName = categories[rule.categoryId]?.name
                val amtText = MoneyUtils.formatInr(rule.amountPaise)
                var dueDay = rule.nextDueEpochDay
                var steps = 0

                while (dueDay <= today && steps < 24) {
                    val dueLabel = if (dueDay == today) "due today" else "due ${DateUtils.formatShortDate(dueDay)}"
                    val rawText = "${rule.title} $amtText $dueLabel — Confirm"
                    if (rawText !in existingDraftRaw) {
                        val draftCmd = ProposedCommand(
                            type = CommandType.EXPENSE,
                            confidence = 1.0,
                            amountPaise = rule.amountPaise,
                            accountId = rule.accountId,
                            accountName = accName,
                            categoryId = rule.categoryId,
                            categoryName = catName,
                            note = rule.title,
                            dateEpochDay = dueDay
                        )
                        val now = System.currentTimeMillis()
                        db.inboxDao().insert(
                            InboxItemEntity(
                                rawText = rawText,
                                inputType = InboxInputType.TEXT,
                                status = InboxStatus.READY_TO_REVIEW,
                                parsedJson = CommandJsonCodec.encode(listOf(draftCmd)),
                                createdAt = now,
                                updatedAt = now
                            )
                        )
                        existingDraftRaw.add(rawText)
                        created++
                    }
                    val nextDue = CommandExecutor.computeNextRecurringDate(dueDay, rule.frequency)
                    if (nextDue <= dueDay) break
                    dueDay = nextDue
                    steps++
                }
                if (dueDay != rule.nextDueEpochDay) {
                    db.recurringRuleDao().update(rule.copy(nextDueEpochDay = dueDay))
                }
            }
            created
        }
        if (createdDrafts > 0) {
            notifications.showInboxReadyNotification(createdDrafts)
        }
        createdDrafts
    }

    /** Removes CONFIRMED/DISCARDED inbox logs older than [retentionDays] to keep inbox_items compact. */
    suspend fun pruneResolvedInbox(retentionDays: Long = 60L): Int {
        val cutoff = System.currentTimeMillis() - TimeUnit.DAYS.toMillis(retentionDays)
        return db.inboxDao().pruneOldResolved(cutoff)
    }

    fun scheduleRetryWorker(isQuotaBackoff: Boolean) {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()
        val builder = OneTimeWorkRequestBuilder<InboxRetryWorker>()
            .setConstraints(constraints)
            .setBackoffCriteria(
                BackoffPolicy.EXPONENTIAL,
                if (isQuotaBackoff) 15L else 1L,
                TimeUnit.MINUTES
            )
        if (isQuotaBackoff) {
            builder.setInitialDelay(15L, TimeUnit.MINUTES)
        }
        WorkManager.getInstance(context).enqueueUniqueWork(
            WORK_INBOX_RETRY,
            ExistingWorkPolicy.REPLACE,
            builder.build()
        )
    }

    companion object {
        const val WORK_INBOX_RETRY = "xtrack_inbox_retry"
        const val WORK_DAILY_CHECK = "xtrack_daily_check"
        const val WORK_PENDING_TASKS_NAG = "xtrack_pending_tasks_nag"

        fun scheduleDailyWorker(context: Context) {
            val req = PeriodicWorkRequestBuilder<DailyCheckWorker>(12, TimeUnit.HOURS).build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                WORK_DAILY_CHECK,
                ExistingPeriodicWorkPolicy.KEEP,
                req
            )
        }

        fun schedulePendingTasksWorker(context: Context) {
            val req = PeriodicWorkRequestBuilder<PendingTasksNagWorker>(2, TimeUnit.HOURS).build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                WORK_PENDING_TASKS_NAG,
                ExistingPeriodicWorkPolicy.KEEP,
                req
            )
        }
    }
}

class InboxRetryWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        val container = (applicationContext as? XTrackApp)?.container ?: return Result.success()
        val userPrefs = container.prefs.getCurrent()
        DateUtils.setTimeZoneId(userPrefs.timeZoneMode.zoneId)
        container.inboxPipeline.retryAllWaiting(fromBackground = true)
        val remaining = container.db.inboxDao().getUnparsed()
        return if (remaining.isEmpty()) Result.success() else Result.retry()
    }
}

class DailyCheckWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        val container = (applicationContext as? XTrackApp)?.container ?: return Result.success()
        val userPrefs = container.prefs.getCurrent()
        DateUtils.setTimeZoneId(userPrefs.timeZoneMode.zoneId)
        container.inboxPipeline.processDueRecurringRules()
        container.inboxPipeline.evaluateBudgets(emptySet())
        container.inboxPipeline.pruneResolvedInbox()
        return Result.success()
    }
}

/**
 * OS-resilient periodic worker that re-alerts the user for any uncompleted tasks due today
 * during waking hours (08:00–21:59 in the app's Local/IST timezone).
 */
class PendingTasksNagWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        val container = (applicationContext as? XTrackApp)?.container ?: return Result.success()
        val userPrefs = container.prefs.getCurrent()
        DateUtils.setTimeZoneId(userPrefs.timeZoneMode.zoneId)
        if (!userPrefs.repeatPendingAlertsEnabled) {
            container.reminderScheduler.cancelPendingTasksRepeatAlarm()
            return Result.success()
        }
        val hour = DateUtils.hourOfDayMillis()
        if (hour in 8..21) {
            container.notifications.syncTodayTasksNotification(
                db = container.db,
                alertUser = true,
                repeatEnabled = true
            )
        }
        return Result.success()
    }
}
