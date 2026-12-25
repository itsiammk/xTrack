package com.example.ui

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.util.Log
import androidx.core.content.FileProvider
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.room.withTransaction
import com.example.XTrackApp
import com.example.ai.AiQueryAnswer
import com.example.ai.ApiKeyTestResult
import com.example.ai.CommandJsonCodec
import com.example.ai.CommandType
import com.example.ai.HybridLocalParser
import com.example.ai.ImageUtils
import com.example.ai.LocalDataSnapshotBuilder
import com.example.ai.MonthlyBriefResult
import com.example.ai.ProposedCommand
import com.example.ai.RuleParser
import com.example.ai.UserHabits
import com.example.data.local.AccountEntity
import com.example.data.local.BudgetEntity
import com.example.data.local.BuyDueType
import com.example.data.local.BuyItemEntity
import com.example.data.local.CategoryEntity
import com.example.data.local.CategoryKind
import com.example.data.local.ExpenseItemEntity
import com.example.data.local.InboxInputType
import com.example.data.local.InboxItemEntity
import com.example.data.local.InboxStatus
import com.example.data.local.LedgerEntryEntity
import com.example.data.local.LedgerKind
import com.example.data.local.MerchantMemoryEntity
import com.example.data.local.ParseErrorCode
import com.example.data.local.ParseTemplateEntity
import com.example.data.local.PersonEntity
import com.example.data.local.RecurringRuleEntity
import com.example.data.local.ReminderEntity
import com.example.data.local.ReminderRepeat
import com.example.data.local.SmsProcessStatus
import com.example.data.local.SmsRawEntity
import com.example.data.local.TodoEntity
import com.example.data.local.TransactionEntity
import com.example.data.local.TransactionType
import com.example.data.prefs.AiModelTier
import com.example.data.prefs.AppTimeZoneMode
import com.example.data.prefs.LockTimeout
import com.example.data.prefs.UserPrefs
import com.example.domain.BeforeYouPayHint
import com.example.domain.BuyVoucherMatch
import com.example.domain.CardMilestoneHint
import com.example.domain.CommandExecutor
import com.example.domain.ExecutionUndoBatch
import com.example.domain.ExpiryRescueItem
import com.example.domain.GhostMoneyItem
import com.example.domain.SafeToSpendSummary
import com.example.domain.SalaryResetCandidate
import com.example.domain.SmartInsightsEngine
import com.example.domain.SmartNudge
import com.example.domain.SubscriptionRadarItem
import com.example.domain.WeeklyResetSummary
import com.example.domain.export.BackupPreview
import com.example.domain.export.JsonBackupManager
import com.example.domain.sms.HistoricalSmsPreview
import com.example.domain.sms.HistoricalSmsProgress
import com.example.domain.sms.MerchantNormalizer
import com.example.domain.sms.RuleSaveScope
import com.example.domain.sms.SmsEditRule
import com.example.domain.sms.SmsEditRuleCodec
import com.example.domain.sms.SmsInboxMetaCodec
import com.example.domain.sms.SmsTrackedSenderCodec
import com.example.domain.sms.TesterPreviewResult
import com.example.domain.sms.TrackedSenderRule
import com.example.domain.util.DateUtils
import com.example.domain.util.MoneyUtils
import com.example.platform.SmsCatchUpWorker
import com.example.platform.XTrackNotificationListener
import com.example.rewards.RewardAccountEntity
import com.example.rewards.RewardCardEntity
import com.example.rewards.RewardOfferEntity
import com.example.rewards.RewardRedemptionEntity
import com.example.ui.theme.AppColorTheme
import com.example.ui.theme.ColorThemeMode
import com.example.ui.theme.ThemeMode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

private const val TAG = "XTrackViewModel"

data class ReviewSession(
    val inboxItem: InboxItemEntity,
    val originalCommands: List<ProposedCommand>,
    val commands: List<ProposedCommand>,
    val latestTransaction: TransactionEntity?
)

data class AddSheetRequest(
    val initialTab: RuleParser.ManualTab = RuleParser.ManualTab.EXPENSE,
    val prefill: RuleParser.ManualPrefill? = null,
    val sourceInboxId: Long? = null,
    val editTransaction: TransactionEntity? = null,
    val editTransactionItems: List<ExpenseItemEntity> = emptyList(),
    val editBuyItem: BuyItemEntity? = null,
    val editTodo: TodoEntity? = null,
    val editReminder: ReminderEntity? = null,
    val editLedgerEntry: LedgerEntryEntity? = null,
    val preselectedPersonId: Long? = null
)

data class MoneyNavRequest(
    val subTab: Int = 0,
    val dayFilter: Long? = null,
    val typeFilter: String? = null,
    val rangeIndex: Int? = null,
    val nonce: Long = System.nanoTime()
)

sealed interface UiEvent {
    data class Toast(
        val message: String,
        val actionLabel: String? = null,
        val durationMs: Long = 4000L,
        val onAction: (() -> Unit)? = null
    ) : UiEvent

    data class ShareFile(val uri: Uri, val mimeType: String, val title: String) : UiEvent
    data object OpenInbox : UiEvent
}

data class XTrackUiState(
    val isLoading: Boolean = true,
    val isOnline: Boolean = true,
    val todayEpochDay: Long = DateUtils.todayEpochDay(),
    val prefs: UserPrefs = UserPrefs(),
    val accounts: List<AccountEntity> = emptyList(),
    val categories: List<CategoryEntity> = emptyList(),
    val transactions: List<TransactionEntity> = emptyList(),
    val expenseItems: List<ExpenseItemEntity> = emptyList(),
    val people: List<PersonEntity> = emptyList(),
    val ledgerEntries: List<LedgerEntryEntity> = emptyList(),
    val recurringRules: List<RecurringRuleEntity> = emptyList(),
    val buyItems: List<BuyItemEntity> = emptyList(),
    val todos: List<TodoEntity> = emptyList(),
    val reminders: List<ReminderEntity> = emptyList(),
    val budgets: List<BudgetEntity> = emptyList(),
    val inboxItems: List<InboxItemEntity> = emptyList(),
    val accountBalances: Map<Long, Long> = emptyMap(),
    val personBalances: Map<Long, Long> = emptyMap(),
    val isParsingInForeground: Boolean = false,
    val isExporting: Boolean = false,
    val activeReview: ReviewSession? = null,
    val activeAddRequest: AddSheetRequest? = null,
    val showExportSheet: Boolean = false,
    val selectedPersonId: Long? = null,
    val moneyFilterAccountId: Long? = null,
    val moneyNavRequest: MoneyNavRequest? = null,
    val pendingCompleteReminder: ReminderEntity? = null,
    val importGeneration: Int = 0,
    val showAskDataSheet: Boolean = false,
    val askDataInitialQuery: String = "",
    val askDataFromComposer: Boolean = false,
    val askDataLoading: Boolean = false,
    val askDataAnswer: AiQueryAnswer? = null,
    val askDataError: String? = null,
    val monthlyBrief: MonthlyBriefResult? = null,
    val isGeneratingBrief: Boolean = false,
    val monthlyBriefError: String? = null,
    val isTestingApiKey: Boolean = false,
    val apiKeyTestResult: ApiKeyTestResult? = null,
    val smsRawLogs: List<SmsRawEntity> = emptyList(),
    val ignoredSmsLogs: List<SmsRawEntity> = emptyList(),
    val parseTemplates: List<ParseTemplateEntity> = emptyList(),
    val merchantMemories: List<MerchantMemoryEntity> = emptyList(),
    val smsEditRules: List<SmsEditRule> = emptyList(),
    val viewingSourceSms: SmsRawEntity? = null,
    val showHistoricalScanSheet: Boolean = false,
    val isScanningHistoricalPreview: Boolean = false,
    val historicalScanPreview: HistoricalSmsPreview? = null,
    val historicalScanProgress: HistoricalSmsProgress? = null,
    val historicalScanError: String? = null,
    val isConfirmingReview: Boolean = false,
    val safeToSpendSummary: SafeToSpendSummary? = null,
    val smartNudges: List<SmartNudge> = emptyList(),
    val buyVoucherMatches: Map<Long, BuyVoucherMatch> = emptyMap(),
    val beforeYouPayHints: Map<Long, BeforeYouPayHint> = emptyMap(),
    val subscriptionRadar: List<SubscriptionRadarItem> = emptyList(),
    val ghostMoneyItems: List<GhostMoneyItem> = emptyList(),
    val expiryRescueItems: List<ExpiryRescueItem> = emptyList(),
    val cardMilestoneHints: List<CardMilestoneHint> = emptyList(),
    val salaryResetCandidate: SalaryResetCandidate? = null,
    val weeklyResetSummary: WeeklyResetSummary? = null,
    val showSalaryResetModal: Boolean = false,
    val showWeeklyResetSheet: Boolean = false,
    val showSubscriptionRadarSheet: Boolean = false,
    val activeCooldownItem: BuyItemEntity? = null,
    val inboxSummary: com.example.domain.InboxSummary = com.example.domain.InboxSummary()
) {
    val activeAccounts: List<AccountEntity> get() = accounts.filter { !it.archived }
    val pendingInboxCount: Int get() = inboxSummary.totalActionableCount
    val waitingInboxCount: Int get() = inboxSummary.waitingCount
    val hasQuotaWait: Boolean
        get() = inboxItems.any { it.status == InboxStatus.UNPARSED && it.errorCode == ParseErrorCode.QUOTA }
}

class XTrackViewModel(application: Application) : AndroidViewModel(application) {
    private val container = (application as XTrackApp).container
    private val repo = container.repository
    private val prefsRepo = container.prefs
    private val pipeline = container.inboxPipeline
    private val executor = container.commandExecutor
    private val scheduler = container.reminderScheduler

    private val _uiState = MutableStateFlow(XTrackUiState())
    val uiState: StateFlow<XTrackUiState> = _uiState.asStateFlow()

    private val _events = MutableSharedFlow<UiEvent>(extraBufferCapacity = 16)
    val events: SharedFlow<UiEvent> = _events.asSharedFlow()

    private var lastUndoBatch: ExecutionUndoBatch? = null
    private var askDataJob: Job? = null
    private var historicalScanJob: Job? = null
    private var lastTodayNotifSignature: String? = null
    private val confirmMutex = Mutex()

    init {
        viewModelScope.launch(Dispatchers.IO) {
            val initialPrefs = prefsRepo.getCurrent()
            DateUtils.setTimeZoneId(initialPrefs.timeZoneMode.zoneId)
            val cachedBrief = MonthlyBriefResult.fromJson(prefsRepo.getMonthlyBriefCacheJson())
            if (cachedBrief != null) {
                _uiState.update { it.copy(monthlyBrief = cachedBrief) }
            }
            repo.ensureDefaultsSeeded()
            pipeline.processDueRecurringRules()
            scheduler.rescheduleAll(container.db)
        }

        // Observe connectivity
        viewModelScope.launch {
            container.connectivity.isOnline.collect { online ->
                val wasOffline = !_uiState.value.isOnline
                _uiState.update { it.copy(isOnline = online) }
                if (online && wasOffline && _uiState.value.waitingInboxCount > 0) {
                    retryAllWaiting(silent = true)
                }
            }
        }

        // Observe preferences
        viewModelScope.launch {
            prefsRepo.prefsFlow.collect { prefs ->
                DateUtils.setTimeZoneId(prefs.timeZoneMode.zoneId)
                _uiState.update {
                    it.copy(
                        prefs = prefs,
                        todayEpochDay = DateUtils.todayEpochDay()
                    )
                }
            }
        }

        // Observe SMS auto-capture tables
        viewModelScope.launch {
            combine(
                container.db.smsRawDao().observeRecent(250),
                container.db.smsRawDao().observeIgnored(100),
                container.db.parseTemplateDao().observeAll(),
                container.db.merchantMemoryDao().observeAll(),
                container.db.smsEditRuleDao().observeAll()
            ) { raw, ignored, tpls, memories, ruleEntities ->
                val rules = ruleEntities.map { e ->
                    SmsEditRule(
                        id = e.id,
                        kind = e.kind,
                        signature = e.signature,
                        targetCommandType = e.targetCommandType,
                        preferredPayee = e.preferredPayee,
                        preferredCategoryName = e.preferredCategoryName,
                        preferredAccountId = e.preferredAccountId,
                        preferredAccountName = e.preferredAccountName,
                        preferredToAccountId = e.preferredToAccountId,
                        preferredToAccountName = e.preferredToAccountName,
                        preferredPersonName = e.preferredPersonName,
                        preferredNote = e.preferredNote,
                        sourceAccountLast4 = e.sourceAccountLast4,
                        sampleSnippet = e.sampleSnippet,
                        hitCount = e.hitCount,
                        updatedAtMillis = e.updatedAtMillis
                    )
                }
                Triple(Triple(raw, ignored, tpls), memories, rules)
            }.collect { (trio, memories, rules) ->
                val (raw, ignored, tpls) = trio
                _uiState.update {
                    it.copy(
                        smsRawLogs = raw,
                        ignoredSmsLogs = ignored,
                        parseTemplates = tpls,
                        merchantMemories = memories,
                        smsEditRules = rules
                    )
                }
            }
        }

        // Combine Room streams + Rewards + Prefs and run balance + smart-insights math on Dispatchers.Default
        viewModelScope.launch {
            val rewardRepo = container.rewardRepository
            val rewardsCombined = combine(
                rewardRepo.accountsFlow,
                rewardRepo.cardsFlow,
                rewardRepo.offersFlow,
                rewardRepo.redemptionsFlow
            ) { rAcc, rCards, rOffers, rRed ->
                RewardSnapshotData(rAcc, rCards, rOffers, rRed)
            }
            combine(
                repo.accounts,
                repo.categories,
                repo.transactions,
                repo.expenseItems,
                repo.people
            ) { acc, cat, tx, ei, ppl ->
                CoreDataA(acc, cat, tx, ei, ppl)
            }.combine(
                combine(
                    repo.ledgerEntries,
                    repo.recurringRules,
                    repo.buyItems,
                    repo.todos,
                    repo.reminders
                ) { le, rr, buy, todo, rem ->
                    CoreDataB(le, rr, buy, todo, rem)
                }
            ) { a, b -> a to b }
                .combine(combine(repo.budgets, repo.inboxItems) { bud, inb -> bud to inb }) { (a, b), (bud, inb) ->
                    Triple(a, b, bud to inb)
                }
                .combine(rewardsCombined) { core, rew -> core to rew }
                .combine(prefsRepo.prefsFlow) { (core, rew), curPrefs ->
                    Triple(core, rew, curPrefs)
                }
                .map { (core, rew, curPrefs) ->
                    val (a, b, c) = core
                    val budgets = c.first
                    val inboxItems = c.second
                    val activeAccounts = a.accounts.filter { !it.archived }
                    val accBalances = repo.computeAccountBalances(a.accounts, a.transactions, b.ledgerEntries)
                    val pplBalances = repo.computePersonBalances(a.people, b.ledgerEntries)
                    val today = DateUtils.todayEpochDay()
                    val sig = buildString {
                        append(today).append('#')
                        b.reminders.filter { !it.done && it.epochDay <= today }
                            .forEach { append("r:${it.id}:${it.epochDay}:${it.timeOfDay}:${it.title}|") }
                        b.todos.filter { !it.done && it.dueEpochDay != null && it.dueEpochDay <= today }
                            .forEach { append("t:${it.id}:${it.dueEpochDay}:${it.title}|") }
                        b.buyItems.filter { !it.done && (it.dueType == BuyDueType.TODAY || (it.dueEpochDay != null && it.dueEpochDay <= today)) }
                            .forEach { append("b:${it.id}:${it.name}|") }
                    }
                    val inboxSummary = com.example.domain.InboxSummary.compute(inboxItems)
                    val safeSummary = SmartInsightsEngine.computeSafeToSpend(
                        accounts = activeAccounts,
                        accountBalances = accBalances,
                        transactions = a.transactions,
                        recurringRules = b.recurringRules,
                        todayEpochDay = today,
                        minBalanceBufferPaise = curPrefs.minBalanceBufferPaise,
                        pendingActionableCount = inboxSummary.totalActionableCount
                    )
                    val voucherMatches = SmartInsightsEngine.matchBuyItemsToVouchers(
                        buyItems = b.buyItems,
                        cards = rew.cards,
                        offers = rew.offers,
                        redemptions = rew.redemptions,
                        todayEpochDay = today
                    )
                    val beforeYouPay = SmartInsightsEngine.buildBeforeYouPayHints(
                        buyItems = b.buyItems,
                        voucherMatches = voucherMatches,
                        cards = rew.cards,
                        offers = rew.offers,
                        safeToSpendPaise = safeSummary.safeToSpendPaise
                    )
                    val subRadar = SmartInsightsEngine.detectSubscriptionRadar(
                        transactions = a.transactions,
                        todayEpochDay = today
                    )
                    val ghostMoney = SmartInsightsEngine.computeGhostMoney(
                        people = a.people,
                        ledgerEntries = b.ledgerEntries,
                        todayEpochDay = today
                    )
                    val expiryRescues = SmartInsightsEngine.computeExpiryRescueItems(
                        offers = rew.offers,
                        cards = rew.cards,
                        redemptions = rew.redemptions,
                        voucherMatches = voucherMatches,
                        buyItems = b.buyItems,
                        todayEpochDay = today
                    )
                    val milestones = SmartInsightsEngine.computeCardMilestoneHints(
                        cards = rew.cards,
                        offers = rew.offers,
                        redemptions = rew.redemptions,
                        buyItems = b.buyItems,
                        todayEpochDay = today
                    )
                    val salaryCandidate = SmartInsightsEngine.findSalaryResetCandidate(
                        transactions = a.transactions,
                        accounts = activeAccounts,
                        accountBalances = accBalances,
                        activeBudgetCount = budgets.size,
                        lastSalaryPromptEpochDay = curPrefs.lastSalaryPromptEpochDay,
                        todayEpochDay = today
                    )
                    val pendingCount = inboxSummary.totalActionableCount
                    val weeklySummary = SmartInsightsEngine.buildWeeklyResetSummary(
                        pendingInboxCount = pendingCount,
                        people = a.people,
                        ledgerEntries = b.ledgerEntries,
                        offers = rew.offers,
                        redemptions = rew.redemptions,
                        todos = b.todos,
                        reminders = b.reminders,
                        transactions = a.transactions,
                        todayEpochDay = today
                    )
                    val nudges = SmartInsightsEngine.computeSmartNudges(
                        pendingInboxCount = pendingCount,
                        expiryRescues = expiryRescues,
                        ghostMoney = ghostMoney,
                        subscriptionRadar = subRadar,
                        salaryReset = salaryCandidate,
                        buyItems = b.buyItems,
                        lastWeeklyResetEpochDay = curPrefs.lastWeeklyResetEpochDay,
                        dismissedNudgesJson = curPrefs.dismissedNudgesJson,
                        todayEpochDay = today
                    )
                    CombinedSnapshot(
                        a = a,
                        b = b,
                        budgets = budgets,
                        inboxItems = inboxItems,
                        inboxSummary = inboxSummary,
                        accountBalances = accBalances,
                        personBalances = pplBalances,
                        today = today,
                        notifSignature = sig,
                        safeSummary = safeSummary,
                        nudges = nudges,
                        voucherMatches = voucherMatches,
                        beforeYouPay = beforeYouPay,
                        subscriptionRadar = subRadar,
                        ghostMoney = ghostMoney,
                        expiryRescues = expiryRescues,
                        milestones = milestones,
                        salaryCandidate = salaryCandidate,
                        weeklySummary = weeklySummary
                    )
                }
                .flowOn(Dispatchers.Default)
                .collect { snap ->
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            todayEpochDay = snap.today,
                            accounts = snap.a.accounts,
                            categories = snap.a.categories,
                            transactions = snap.a.transactions,
                            expenseItems = snap.a.expenseItems,
                            people = snap.a.people,
                            ledgerEntries = snap.b.ledgerEntries,
                            recurringRules = snap.b.recurringRules,
                            buyItems = snap.b.buyItems,
                            todos = snap.b.todos,
                            reminders = snap.b.reminders,
                            budgets = snap.budgets,
                            inboxItems = snap.inboxItems,
                            inboxSummary = snap.inboxSummary,
                            accountBalances = snap.accountBalances,
                            personBalances = snap.personBalances,
                            safeToSpendSummary = snap.safeSummary,
                            smartNudges = snap.nudges,
                            buyVoucherMatches = snap.voucherMatches,
                            beforeYouPayHints = snap.beforeYouPay,
                            subscriptionRadar = snap.subscriptionRadar,
                            ghostMoneyItems = snap.ghostMoney,
                            expiryRescueItems = snap.expiryRescues,
                            cardMilestoneHints = snap.milestones,
                            salaryResetCandidate = snap.salaryCandidate,
                            weeklyResetSummary = snap.weeklySummary
                        )
                    }
                    if (snap.notifSignature != lastTodayNotifSignature) {
                        lastTodayNotifSignature = snap.notifSignature
                        val repeatEnabled = _uiState.value.prefs.repeatPendingAlertsEnabled
                        withContext(Dispatchers.IO) {
                            container.notifications.updateTodayTasksNotification(
                                reminders = snap.b.reminders,
                                todos = snap.b.todos,
                                buyItems = snap.b.buyItems,
                                alertUser = false,
                                repeatEnabled = repeatEnabled
                            )
                        }
                    }
                }
        }
    }

    private data class RewardSnapshotData(
        val accounts: List<RewardAccountEntity>,
        val cards: List<RewardCardEntity>,
        val offers: List<RewardOfferEntity>,
        val redemptions: List<RewardRedemptionEntity>
    )

    private data class CoreDataA(
        val accounts: List<AccountEntity>,
        val categories: List<CategoryEntity>,
        val transactions: List<TransactionEntity>,
        val expenseItems: List<ExpenseItemEntity>,
        val people: List<PersonEntity>
    )

    private data class CoreDataB(
        val ledgerEntries: List<LedgerEntryEntity>,
        val recurringRules: List<RecurringRuleEntity>,
        val buyItems: List<BuyItemEntity>,
        val todos: List<TodoEntity>,
        val reminders: List<ReminderEntity>
    )

    private data class CombinedSnapshot(
        val a: CoreDataA,
        val b: CoreDataB,
        val budgets: List<BudgetEntity>,
        val inboxItems: List<InboxItemEntity>,
        val inboxSummary: com.example.domain.InboxSummary,
        val accountBalances: Map<Long, Long>,
        val personBalances: Map<Long, Long>,
        val today: Long,
        val notifSignature: String,
        val safeSummary: SafeToSpendSummary,
        val nudges: List<SmartNudge>,
        val voucherMatches: Map<Long, BuyVoucherMatch>,
        val beforeYouPay: Map<Long, BeforeYouPayHint>,
        val subscriptionRadar: List<SubscriptionRadarItem>,
        val ghostMoney: List<GhostMoneyItem>,
        val expiryRescues: List<ExpiryRescueItem>,
        val milestones: List<CardMilestoneHint>,
        val salaryCandidate: SalaryResetCandidate?,
        val weeklySummary: WeeklyResetSummary
    )

    fun emitToast(
        message: String,
        actionLabel: String? = null,
        durationMs: Long = if (actionLabel != null) 8000L else 4000L,
        onAction: (() -> Unit)? = null
    ) {
        _events.tryEmit(UiEvent.Toast(message, actionLabel, durationMs, onAction))
    }

    fun onAppResume() {
        val currentPrefs = _uiState.value.prefs
        DateUtils.setTimeZoneId(currentPrefs.timeZoneMode.zoneId)
        val newToday = DateUtils.todayEpochDay()
        val dayChanged = newToday != _uiState.value.todayEpochDay
        if (dayChanged) {
            _uiState.update { it.copy(todayEpochDay = newToday) }
        }
        viewModelScope.launch {
            pipeline.processDueRecurringRules()
            if (dayChanged) {
                lastTodayNotifSignature = null
                val s = _uiState.value
                container.notifications.updateTodayTasksNotification(
                    reminders = s.reminders,
                    todos = s.todos,
                    buyItems = s.buyItems,
                    alertUser = false,
                    repeatEnabled = s.prefs.repeatPendingAlertsEnabled
                )
                scheduler.rescheduleAll(container.db)
            }
        }
    }

    // ---- Capture & Inbox Pipeline ----

    fun submitComposer(text: String, isVoice: Boolean, allowQuestionAutoRoute: Boolean = true) {
        val clean = text.trim()
        if (clean.isEmpty()) return

        if (allowQuestionAutoRoute && HybridLocalParser.looksLikeDataQuestion(clean)) {
            openAskDataSheet(initialQuery = clean, fromComposer = true)
            askYourData(clean)
            return
        }

        viewModelScope.launch {
            val currentPrefs = _uiState.value.prefs
            val saved = pipeline.capture(
                rawText = clean,
                inputType = if (isVoice) InboxInputType.VOICE else InboxInputType.TEXT
            )

            // Instant local fast-path for simple unambiguous single-intent inputs (works offline too!)
            if (currentPrefs.aiHybridLocalEnabled) {
                val habits = prefsRepo.getHabits()
                val localDraft = HybridLocalParser.tryFastLocalParse(
                    rawText = clean,
                    accounts = _uiState.value.activeAccounts,
                    categories = _uiState.value.categories,
                    habits = habits,
                    people = _uiState.value.people
                )
                if (localDraft != null) {
                    val readyItem = saved.copy(
                        status = InboxStatus.READY_TO_REVIEW,
                        errorCode = null,
                        parsedJson = CommandJsonCodec.encode(listOf(localDraft)),
                        updatedAt = System.currentTimeMillis()
                    )
                    repo.updateInboxItem(readyItem)
                    openReviewForInbox(readyItem)
                    return@launch
                }
            }

            if (currentPrefs.offlineOnlyMode) {
                emitToast("Saved locally in Inbox (Offline-only AI mode). Tap Inbox to file or review.")
                return@launch
            }

            if (!container.connectivity.checkOnlineNow()) {
                emitToast("Saved offline. I'll understand it when internet is back.")
                return@launch
            }
            emitToast("Saved. Understanding it…", durationMs = 2500L)
            _uiState.update { it.copy(isParsingInForeground = true) }
            try {
                val parsed = pipeline.parseItem(saved.id)
                if (parsed != null && parsed.status == InboxStatus.READY_TO_REVIEW) {
                    handleReadyInboxItem(parsed, allowQuickSave = currentPrefs.aiQuickSaveEnabled)
                } else if (parsed != null) {
                    val detail = pipeline.lastParseErrorMessage?.takeIf { it.isNotBlank() }
                    val msg = when (parsed.errorCode) {
                        ParseErrorCode.QUOTA -> "AI limit reached — saved in Inbox, will retry."
                        ParseErrorCode.OFFLINE -> "Saved offline. Will understand when online."
                        ParseErrorCode.TIMEOUT -> "Timed out — saved in Inbox, will retry."
                        else -> detail ?: "Saved in Inbox. Tap Inbox to retry or file manually."
                    }
                    emitToast(msg)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                Log.e(TAG, "Composer parse failed unexpectedly", t)
                emitToast(t.localizedMessage ?: "Saved in Inbox. Tap Inbox to retry or file manually.")
            } finally {
                _uiState.update { it.copy(isParsingInForeground = false) }
            }
        }
    }

    fun submitSharedTextOrLink(rawText: String) {
        val clean = rawText.trim()
        if (clean.isEmpty()) return
        val extracted = if (clean.contains("http://", ignoreCase = true) || clean.contains("https://", ignoreCase = true)) {
            SmartInsightsEngine.extractProductHintFromShareText(clean)
        } else clean
        submitComposer(extracted, isVoice = false, allowQuestionAutoRoute = false)
    }

    fun submitReceiptImage(uri: Uri, hintText: String = "") {
        viewModelScope.launch {
            if (_uiState.value.prefs.offlineOnlyMode) {
                emitToast("Offline-only AI mode is enabled. Turn it off in Settings to scan receipt images.")
                return@launch
            }
            if (!container.connectivity.checkOnlineNow()) {
                emitToast("Connect to the internet to scan receipts or screenshots.")
                return@launch
            }
            emitToast("Scanning image…", durationMs = 3000L)
            _uiState.update { it.copy(isParsingInForeground = true) }
            try {
                val bitmap = withContext(Dispatchers.IO) {
                    ImageUtils.decodeScaledBitmap(getApplication(), uri)
                }
                if (bitmap == null) {
                    emitToast("Couldn't read that image. Try another photo or screenshot.")
                    return@launch
                }
                val rawLabel = hintText.trim().ifBlank { "[Receipt / Screenshot scan]" }
                val saved = pipeline.capture(rawText = rawLabel, inputType = InboxInputType.TEXT)
                val parsed = try {
                    pipeline.parseImageItem(saved.id, bitmap)
                } finally {
                    if (!bitmap.isRecycled) bitmap.recycle()
                }
                if (parsed != null && parsed.status == InboxStatus.READY_TO_REVIEW) {
                    openReviewForInbox(parsed)
                } else {
                    val detail = pipeline.lastParseErrorMessage?.takeIf { it.isNotBlank() }
                    emitToast(detail ?: "Couldn't extract details from that image.")
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                Log.e(TAG, "Receipt image scan failed unexpectedly", t)
                emitToast(t.localizedMessage ?: "Couldn't scan that image right now.")
            } finally {
                _uiState.update { it.copy(isParsingInForeground = false) }
            }
        }
    }

    private suspend fun handleReadyInboxItem(item: InboxItemEntity, allowQuickSave: Boolean) {
        val rawCmds = item.parsedJson?.let { CommandJsonCodec.decodeStrict(it) } ?: emptyList()
        val enriched = executor.enrichForReview(rawCmds)
        val latestTx = container.db.transactionDao().getMostRecent()
        if (allowQuickSave && enriched.size == 1) {
            val cmd = enriched.first()
            val canQuickSave = cmd.confidence >= 0.95 &&
                !cmd.possibleDuplicate &&
                cmd.type !in setOf(CommandType.UNKNOWN, CommandType.EDIT_LAST) &&
                cmd.computeEmptyRequiredFields(latestTx != null).isEmpty()
            if (canQuickSave) {
                executeAndFinalizeBatch(
                    inboxItem = item,
                    originalCommands = enriched,
                    confirmedCommands = enriched,
                    quickSave = true
                )
                return
            }
        }
        _uiState.update {
            it.copy(
                activeReview = ReviewSession(
                    inboxItem = item,
                    originalCommands = enriched,
                    commands = enriched,
                    latestTransaction = latestTx
                )
            )
        }
    }

    fun forceRefineReviewWithAi() {
        val session = _uiState.value.activeReview ?: return
        retryInboxItem(session.inboxItem.id)
    }

    fun openReviewForInbox(item: InboxItemEntity) {
        viewModelScope.launch {
            val rawCmds = item.parsedJson?.let { CommandJsonCodec.decodeStrict(it) } ?: emptyList()
            val enriched = executor.enrichForReview(rawCmds)
            val latestTx = container.db.transactionDao().getMostRecent()
            _uiState.update {
                it.copy(
                    activeReview = ReviewSession(
                        inboxItem = item,
                        originalCommands = enriched,
                        commands = enriched,
                        latestTransaction = latestTx
                    )
                )
            }
        }
    }

    fun updateReviewCommands(updated: List<ProposedCommand>) {
        _uiState.update { state ->
            state.activeReview?.let { session ->
                state.copy(activeReview = session.copy(commands = updated))
            } ?: state
        }
    }

    fun dismissReviewKeepForLater() {
        val session = _uiState.value.activeReview ?: return
        viewModelScope.launch {
            // Persist any edits made in review back into parsedJson while keeping SMS metadata intact
            var encoded = CommandJsonCodec.encode(session.commands)
            val existingMeta = SmsInboxMetaCodec.extractFromCommandJson(session.inboxItem.parsedJson)
            if (existingMeta != null) {
                encoded = SmsInboxMetaCodec.attachToCommandJson(encoded, existingMeta)
            }
            repo.updateInboxItem(
                session.inboxItem.copy(
                    status = InboxStatus.READY_TO_REVIEW,
                    parsedJson = encoded,
                    updatedAt = System.currentTimeMillis()
                )
            )
            _uiState.update { it.copy(activeReview = null) }
            emitToast("Kept in Inbox for later")
        }
    }

    fun discardReviewAll() {
        val session = _uiState.value.activeReview ?: return
        val prev = session.inboxItem
        viewModelScope.launch {
            repo.updateInboxItem(prev.copy(status = InboxStatus.DISCARDED, updatedAt = System.currentTimeMillis()))
            _uiState.update { it.copy(activeReview = null) }
            emitToast("Discarded entry", actionLabel = "Undo") {
                viewModelScope.launch { repo.updateInboxItem(prev) }
            }
        }
    }

    fun confirmReview(ruleScope: RuleSaveScope = RuleSaveScope.ALWAYS_APPLY) {
        if (_uiState.value.isConfirmingReview) return
        val session = _uiState.value.activeReview ?: return
        viewModelScope.launch {
            confirmMutex.withLock {
                if (_uiState.value.isConfirmingReview) return@withLock
                val currentSession = _uiState.value.activeReview
                if (currentSession == null || currentSession.inboxItem.id != session.inboxItem.id) return@withLock
                _uiState.update { it.copy(isConfirmingReview = true) }
                try {
                    executeAndFinalizeBatch(
                        inboxItem = currentSession.inboxItem,
                        originalCommands = currentSession.originalCommands,
                        confirmedCommands = currentSession.commands,
                        quickSave = false,
                        ruleScope = ruleScope
                    )
                } finally {
                    _uiState.update { it.copy(isConfirmingReview = false) }
                }
            }
        }
    }

    private suspend fun executeAndFinalizeBatch(
        inboxItem: InboxItemEntity,
        originalCommands: List<ProposedCommand>,
        confirmedCommands: List<ProposedCommand>,
        quickSave: Boolean,
        ruleScope: RuleSaveScope = RuleSaveScope.ALWAYS_APPLY
    ) {
        try {
            val batch = executor.executeConfirmed(
                inboxItemId = inboxItem.id,
                commands = confirmedCommands
            )
            // Learn from user's corrections & confirmed mappings and persist habits for future AI CONTEXT
            val currentHabits = prefsRepo.getHabits()
            val updatedHabits = UserHabits.learnFromReview(
                current = currentHabits,
                originalCommands = originalCommands,
                confirmedCommands = confirmedCommands,
                rawInputText = inboxItem.rawText
            )
            prefsRepo.saveHabits(updatedHabits)

            val (learnedSmsRule, updatedPendingSmsCount) = withContext(Dispatchers.IO) {
                val meta = SmsInboxMetaCodec.extractFromCommandJson(inboxItem.parsedJson)
                val learned = container.smsEditLearner.learnFromInboxConfirmation(
                    inboxItem = inboxItem,
                    originalCommands = originalCommands,
                    confirmedCommands = confirmedCommands,
                    categories = _uiState.value.categories,
                    scope = ruleScope
                )
                // Record correction against the regex template so noisy templates auto-quarantine
                if (inboxItem.smsId != null && meta?.templateId != null && originalCommands != confirmedCommands) {
                    val orig = originalCommands.firstOrNull()
                    val conf = confirmedCommands.firstOrNull()
                    val materialCorrection = orig != null && conf != null &&
                        (orig.type != conf.type || orig.amountPaise != conf.amountPaise)
                    if (materialCorrection) {
                        container.smsProcessorPipeline.recordTemplateCorrection(meta.templateId)
                    }
                }
                var propagated = 0
                if (inboxItem.smsId != null && learned) {
                    val chosenAccId = confirmedCommands.firstOrNull {
                        it.type != CommandType.UNKNOWN && it.accountId != null
                    }?.accountId
                    val chosenAcc = chosenAccId?.let { id ->
                        _uiState.value.accounts.firstOrNull { it.id == id } ?: container.db.accountDao().getById(id)
                    }
                    if (chosenAcc != null) {
                        val rawSms = container.db.smsRawDao().getById(inboxItem.smsId)
                        val senderStr = rawSms?.sender ?: meta?.sender.orEmpty()
                        val bodyStr = rawSms?.body ?: inboxItem.rawText
                        val bodySig = meta?.bodySignature ?: SmsEditRuleCodec.buildMessageSignature(senderStr, bodyStr)
                        propagated = container.smsProcessorPipeline.applyLearnedAccountToPendingInbox(
                            account = chosenAcc,
                            sender = senderStr,
                            last4 = meta?.accountLast4,
                            bodySignature = bodySig,
                            excludeInboxId = inboxItem.id
                        )
                    }
                    container.smsProcessorPipeline.refreshDailySummaryNotification()
                }
                learned to propagated
            }

            lastUndoBatch = batch
            batch.createdReminders.forEach { scheduler.schedule(it) }
            if (batch.touchedExpenseCategoryIds.isNotEmpty()) {
                pipeline.evaluateBudgets(batch.touchedExpenseCategoryIds, batch.touchedExpenseEpochDays)
            }
            _uiState.update { it.copy(activeReview = null) }
            val ruleSuffix = when {
                learnedSmsRule && updatedPendingSmsCount > 0 ->
                    " · Rule saved + updated $updatedPendingSmsCount other SMS"
                learnedSmsRule -> " · Rule saved for similar SMS"
                else -> ""
            }
            val label = when {
                quickSave && confirmedCommands.size == 1 -> {
                    val summary = confirmedCommands.first().understood.takeIf { it.isNotBlank() }
                        ?: "Saved 1 entry"
                    "Quick-saved: $summary$ruleSuffix"
                }
                batch.createdReminders.size == 1 && batch.count == 1 -> {
                    val r = batch.createdReminders.first()
                    val whenStr = "${DateUtils.formatShortDate(r.epochDay)} at ${DateUtils.formatTime12h(r.timeOfDay)}"
                    if (!hasNotificationPermission()) {
                        "Reminder saved ($whenStr) — enable Notifications in Settings"
                    } else {
                        "Reminder set for $whenStr"
                    }
                }
                batch.createdReminders.isNotEmpty() && !hasNotificationPermission() -> {
                    val base = if (batch.count == 1) "Saved 1 entry" else "Saved ${batch.count} entries"
                    "$base · Enable Notifications in Settings for reminder alerts"
                }
                batch.count == 1 -> "Saved 1 entry$ruleSuffix"
                else -> "Saved ${batch.count} entries$ruleSuffix"
            }
            emitToast(
                message = label,
                actionLabel = "Undo",
                durationMs = if (quickSave) 6_000L else 10_000L
            ) {
                undoLastBatch()
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed confirming commands", e)
            emitToast("Could not save entries: ${e.localizedMessage ?: "unknown error"}")
        }
    }

    private fun undoLastBatch() {
        val batch = lastUndoBatch ?: return
        lastUndoBatch = null
        viewModelScope.launch {
            try {
                executor.undoBatch(batch)
                batch.createdReminderIds.forEach { scheduler.cancel(it) }
                emitToast("Reverted ${batch.count} entries")
            } catch (e: Exception) {
                Log.e(TAG, "Undo batch failed", e)
                emitToast("Couldn't undo: ${e.localizedMessage ?: "error"}")
            }
        }
    }

    fun retryInboxItem(itemId: Long, editedRawText: String? = null) {
        viewModelScope.launch {
            if (_uiState.value.prefs.offlineOnlyMode) {
                emitToast("Offline-only AI mode is enabled. File manually or turn off Offline-only AI in Settings.")
                return@launch
            }
            if (!container.connectivity.checkOnlineNow()) {
                emitToast("Still offline. Will retry when internet returns.")
                return@launch
            }
            if (editedRawText != null) {
                val existing = repo.getInboxItem(itemId)
                if (existing != null) {
                    repo.updateInboxItem(existing.copy(rawText = editedRawText.trim(), status = InboxStatus.UNPARSED, attempts = 0))
                }
            }
            _uiState.update { it.copy(isParsingInForeground = true, activeReview = null) }
            try {
                val result = pipeline.parseItem(itemId)
                if (result?.status == InboxStatus.READY_TO_REVIEW) {
                    openReviewForInbox(result)
                } else {
                    val detail = pipeline.lastParseErrorMessage?.takeIf { it.isNotBlank() }
                    emitToast(detail ?: "Still couldn't parse. You can file it manually.")
                }
            } finally {
                _uiState.update { it.copy(isParsingInForeground = false) }
            }
        }
    }

    fun retryAllWaiting(silent: Boolean = false) {
        viewModelScope.launch {
            if (_uiState.value.prefs.offlineOnlyMode) {
                if (!silent) emitToast("Offline-only AI mode is enabled in Settings.")
                return@launch
            }
            if (!container.connectivity.checkOnlineNow()) {
                if (!silent) emitToast("You're offline. Will retry automatically once connected.")
                return@launch
            }
            _uiState.update { it.copy(isParsingInForeground = true) }
            try {
                val count = pipeline.retryAllWaiting(fromBackground = false)
                if (!silent) {
                    emitToast(if (count > 0) "$count entries ready to review" else "No waiting entries ready yet")
                }
            } finally {
                _uiState.update { it.copy(isParsingInForeground = false) }
            }
        }
    }

    fun deleteInboxItem(item: InboxItemEntity) {
        deleteInboxItems(setOf(item.id))
    }

    fun deleteInboxItems(itemIds: Set<Long>) {
        if (itemIds.isEmpty()) return
        viewModelScope.launch {
            val snapshots = withContext(Dispatchers.IO) {
                val list = mutableListOf<Pair<InboxItemEntity, String?>>()
                container.db.withTransaction {
                    for (id in itemIds) {
                        val existing = container.db.inboxDao().getById(id) ?: continue
                        val priorStatus = existing.smsId?.let { sId ->
                            container.db.smsRawDao().getById(sId)?.processedStatus
                        }
                        list.add(existing to priorStatus)
                        container.db.inboxDao().deleteById(id)
                        existing.smsId?.let { sId ->
                            container.db.smsRawDao().updateStatus(sId, SmsProcessStatus.IGNORED)
                        }
                    }
                }
                if (list.any { it.first.smsId != null }) {
                    container.smsProcessorPipeline.refreshDailySummaryNotification()
                }
                list
            }
            if (snapshots.isEmpty()) return@launch
            val label = if (snapshots.size == 1) "Deleted inbox item" else "Deleted ${snapshots.size} inbox items"
            emitToast(label, actionLabel = "Undo", durationMs = 8_000L) {
                viewModelScope.launch {
                    withContext(Dispatchers.IO) {
                        container.db.withTransaction {
                            for ((item, priorStatus) in snapshots) {
                                container.db.inboxDao().insert(item)
                                val sId = item.smsId
                                if (sId != null && !priorStatus.isNullOrBlank()) {
                                    container.db.smsRawDao().updateStatus(sId, priorStatus)
                                }
                            }
                        }
                        if (snapshots.any { it.first.smsId != null }) {
                            container.smsProcessorPipeline.refreshDailySummaryNotification()
                        }
                    }
                }
            }
        }
    }

    fun fileInboxManually(item: InboxItemEntity) {
        val prefill = RuleParser.extractPrefill(item.rawText)
        _uiState.update {
            it.copy(
                activeReview = null,
                activeAddRequest = AddSheetRequest(
                    initialTab = prefill.tab,
                    prefill = prefill,
                    sourceInboxId = item.id
                )
            )
        }
    }

    // ---- Manual Add / Edit Sheet ----

    fun openAddSheet(request: AddSheetRequest = AddSheetRequest()) {
        _uiState.update { it.copy(activeAddRequest = request) }
    }

    fun closeAddSheet() {
        _uiState.update { it.copy(activeAddRequest = null) }
    }

    fun openReminderById(reminderId: Long) {
        viewModelScope.launch {
            val rem = container.db.reminderDao().getById(reminderId) ?: return@launch
            openAddSheet(AddSheetRequest(initialTab = RuleParser.ManualTab.REMINDER, editReminder = rem))
        }
    }

    fun saveManualTransaction(
        tx: TransactionEntity,
        items: List<ExpenseItemEntity>,
        sourceInboxId: Long?
    ) {
        viewModelScope.launch {
            val isEdit = tx.id != 0L
            val previousPair = if (isEdit) {
                val old = container.db.transactionDao().getById(tx.id)
                val oldItems = container.db.expenseItemDao().getForTransaction(tx.id)
                if (old != null) old to oldItems else null
            } else null

            val savedInboxItem = if (sourceInboxId != null) repo.getInboxItem(sourceInboxId) else null
            val savedInboxMeta = savedInboxItem?.parsedJson?.let { SmsInboxMetaCodec.extractFromCommandJson(it) }
            val linkedSmsId = savedInboxItem?.smsId ?: tx.smsId
            val finalTx = if (savedInboxItem != null && (savedInboxItem.smsId != null || savedInboxMeta != null)) {
                tx.copy(
                    sourceInboxId = sourceInboxId,
                    source = com.example.data.local.TransactionSource.SMS,
                    smsId = savedInboxItem.smsId ?: tx.smsId,
                    upiRef = savedInboxMeta?.upiRef ?: tx.upiRef,
                    confidence = savedInboxItem.confidence ?: savedInboxMeta?.confidence ?: tx.confidence
                )
            } else {
                tx
            }

            val savedId = repo.saveTransaction(finalTx, items)
            prefsRepo.setDefaultAccountId(finalTx.accountId)
            if (savedInboxItem != null) {
                repo.updateInboxItem(savedInboxItem.copy(status = InboxStatus.CONFIRMED, updatedAt = System.currentTimeMillis()))
                savedInboxItem.smsId?.let { sId ->
                    withContext(Dispatchers.IO) {
                        container.db.smsRawDao().updateStatus(sId, com.example.data.local.SmsProcessStatus.CONFIRMED)
                    }
                }
            }
            if (finalTx.type == TransactionType.EXPENSE && finalTx.categoryId != null) {
                pipeline.evaluateBudgets(setOf(finalTx.categoryId), setOf(finalTx.dateEpochDay))
            }

            val accName = _uiState.value.accounts.firstOrNull { it.id == finalTx.accountId }?.name
            val toAccName = finalTx.toAccountId?.let { tid -> _uiState.value.accounts.firstOrNull { it.id == tid }?.name }
            val catObj = finalTx.categoryId?.let { cid -> _uiState.value.categories.firstOrNull { it.id == cid } }

            // Learn full SMS edit rule when filing an SMS Inbox draft manually or editing an SMS-sourced transaction
            val shouldLearnEditRule = (savedInboxItem != null && (savedInboxItem.smsId != null || savedInboxMeta != null)) ||
                (isEdit && linkedSmsId != null)
            if (shouldLearnEditRule) {
                withContext(Dispatchers.IO) {
                    val rawSms = linkedSmsId?.let { container.db.smsRawDao().getById(it) }
                    val sender = rawSms?.sender ?: savedInboxMeta?.sender.orEmpty()
                    val body = rawSms?.body ?: savedInboxItem?.rawText.orEmpty()
                    if (body.isNotBlank()) {
                        container.smsEditLearner.learnFromManualTransactionSave(
                            sender = sender,
                            body = body,
                            meta = savedInboxMeta,
                            tx = finalTx,
                            accountName = accName,
                            toAccountName = toAccName,
                            categoryName = catObj?.name
                        )
                    }
                    val resolvedAcc = _uiState.value.accounts.firstOrNull { it.id == finalTx.accountId }
                        ?: container.db.accountDao().getById(finalTx.accountId)
                    if (resolvedAcc != null) {
                        container.smsProcessorPipeline.applyLearnedAccountToPendingInbox(
                            account = resolvedAcc,
                            sender = sender,
                            last4 = savedInboxMeta?.accountLast4,
                            excludeInboxId = sourceInboxId
                        )
                    }
                    container.smsProcessorPipeline.refreshDailySummaryNotification()
                }
            }

            // Merchant category learning & optional "apply to past similar entries" prompt
            val categoryChanged = previousPair != null && previousPair.first.categoryId != finalTx.categoryId
            val shouldLearnCategory = !finalTx.payee.isNullOrBlank() &&
                finalTx.categoryId != null &&
                finalTx.type != TransactionType.TRANSFER &&
                (categoryChanged || finalTx.source == com.example.data.local.TransactionSource.SMS)

            var similarPastIds = emptyList<Long>()
            var learnedDisplay: String? = null
            if (shouldLearnCategory && catObj != null) {
                container.merchantMemoryManager.rememberCategory(finalTx.payee, catObj.name, finalTx.type)
                learnedDisplay = MerchantNormalizer.toDisplayName(finalTx.payee) ?: finalTx.payee
                if (categoryChanged) {
                    similarPastIds = container.merchantMemoryManager.findPastSimilarIds(
                        rawMerchant = finalTx.payee,
                        targetCategoryId = catObj.id,
                        excludeTxId = savedId
                    )
                }
            }

            closeAddSheet()
            if (similarPastIds.isNotEmpty() && finalTx.categoryId != null) {
                val count = similarPastIds.size
                val targetCatId = finalTx.categoryId
                val label = learnedDisplay ?: "merchant"
                emitToast(
                    message = "Rule saved for $label ($count similar)",
                    actionLabel = "Apply to $count",
                    durationMs = 9000L
                ) {
                    viewModelScope.launch {
                        val applied = container.merchantMemoryManager.applyCategoryToPastTransactions(
                            txIds = similarPastIds,
                            categoryId = targetCatId
                        )
                        emitToast("Updated $applied past entries for $label")
                    }
                }
            } else {
                emitToast(
                    if (isEdit) "Transaction updated" else "Saved entry",
                    actionLabel = "Undo",
                    durationMs = 8000L
                ) {
                    viewModelScope.launch {
                        if (isEdit && previousPair != null) {
                            repo.saveTransaction(previousPair.first, previousPair.second)
                        } else {
                            repo.deleteTransaction(savedId)
                        }
                    }
                }
            }
        }
    }

    fun deleteTransaction(txId: Long) {
        viewModelScope.launch {
            val removed = repo.deleteTransaction(txId) ?: return@launch
            emitToast("Transaction deleted", actionLabel = "Undo", durationMs = 8000L) {
                viewModelScope.launch { repo.restoreTransaction(removed.first, removed.second) }
            }
        }
    }

    fun duplicateTransaction(tx: TransactionEntity, items: List<ExpenseItemEntity>) {
        viewModelScope.launch {
            val copyTx = tx.copy(id = 0L, dateEpochDay = DateUtils.todayEpochDay(), createdAt = System.currentTimeMillis())
            val newId = repo.saveTransaction(copyTx, items.map { it.copy(id = 0L, transactionId = 0L) })
            emitToast("Duplicated entry", actionLabel = "Undo") {
                viewModelScope.launch { repo.deleteTransaction(newId) }
            }
        }
    }

    fun saveLedgerEntry(entry: LedgerEntryEntity, sourceInboxId: Long?) {
        viewModelScope.launch {
            val isEdit = entry.id != 0L
            val previous = if (isEdit) _uiState.value.ledgerEntries.firstOrNull { it.id == entry.id } else null
            val savedInboxItem = if (sourceInboxId != null) repo.getInboxItem(sourceInboxId) else null
            val savedInboxMeta = savedInboxItem?.parsedJson?.let { SmsInboxMetaCodec.extractFromCommandJson(it) }
            val finalEntry = if (sourceInboxId != null && entry.sourceInboxId == null) {
                entry.copy(sourceInboxId = sourceInboxId)
            } else entry

            val id = repo.saveLedgerEntry(finalEntry)
            prefsRepo.setDefaultAccountId(finalEntry.accountId)
            if (savedInboxItem != null) {
                repo.updateInboxItem(savedInboxItem.copy(status = InboxStatus.CONFIRMED, updatedAt = System.currentTimeMillis()))
                if (savedInboxItem.smsId != null || savedInboxMeta != null) {
                    withContext(Dispatchers.IO) {
                        savedInboxItem.smsId?.let { sId ->
                            container.db.smsRawDao().updateStatus(sId, com.example.data.local.SmsProcessStatus.CONFIRMED)
                        }
                        val rawSms = savedInboxItem.smsId?.let { container.db.smsRawDao().getById(it) }
                        val sender = rawSms?.sender ?: savedInboxMeta?.sender.orEmpty()
                        val body = rawSms?.body ?: savedInboxItem.rawText
                        val personName = _uiState.value.people.firstOrNull { it.id == finalEntry.personId }?.name
                            ?: container.db.personDao().getById(finalEntry.personId)?.name
                            ?: "Person"
                        val accountName = _uiState.value.accounts.firstOrNull { it.id == finalEntry.accountId }?.name
                        container.smsEditLearner.learnFromManualLedgerSave(
                            sender = sender,
                            body = body,
                            meta = savedInboxMeta,
                            entry = finalEntry,
                            personName = personName,
                            accountName = accountName
                        )
                        val resolvedAcc = _uiState.value.accounts.firstOrNull { it.id == finalEntry.accountId }
                            ?: container.db.accountDao().getById(finalEntry.accountId)
                        if (resolvedAcc != null) {
                            container.smsProcessorPipeline.applyLearnedAccountToPendingInbox(
                                account = resolvedAcc,
                                sender = sender,
                                last4 = savedInboxMeta?.accountLast4,
                                excludeInboxId = sourceInboxId
                            )
                        }
                        container.smsProcessorPipeline.refreshDailySummaryNotification()
                    }
                }
            }
            closeAddSheet()
            emitToast(
                if (isEdit) "Ledger entry updated" else "Ledger entry saved",
                actionLabel = "Undo"
            ) {
                viewModelScope.launch {
                    if (isEdit && previous != null) {
                        repo.saveLedgerEntry(previous)
                    } else {
                        repo.deleteLedgerEntry(id)
                    }
                }
            }
        }
    }

    fun deleteLedgerEntry(entry: LedgerEntryEntity) {
        viewModelScope.launch {
            repo.deleteLedgerEntry(entry.id)
            emitToast("Ledger entry deleted", actionLabel = "Undo") {
                viewModelScope.launch { repo.saveLedgerEntry(entry.copy(id = 0L)) }
            }
        }
    }

    fun createPerson(name: String, aliases: String = "", onCreated: ((Long) -> Unit)? = null) {
        val clean = name.trim()
        if (clean.isEmpty()) return
        viewModelScope.launch {
            val id = repo.insertPerson(PersonEntity(name = clean, aliases = aliases.trim()))
            onCreated?.invoke(id)
            emitToast("Added $clean")
        }
    }

    fun updatePerson(person: PersonEntity, newName: String, newAliases: String) {
        val clean = newName.trim()
        if (clean.isEmpty()) return
        viewModelScope.launch {
            repo.updatePerson(person.copy(name = clean, aliases = newAliases.trim()))
            emitToast("Updated $clean")
        }
    }

    fun deletePerson(person: PersonEntity) {
        viewModelScope.launch {
            repo.deletePersonWithEntries(person)
            _uiState.update { cur ->
                if (cur.selectedPersonId == person.id) cur.copy(selectedPersonId = null) else cur
            }
            emitToast("Deleted ${person.name}")
        }
    }

    fun createCategoryQuick(name: String, kind: String, icon: String = "other", colorHex: String = "#52525B", onCreated: ((Long) -> Unit)? = null) {
        val clean = name.trim()
        if (clean.isEmpty()) return
        viewModelScope.launch {
            val id = repo.insertCategory(
                CategoryEntity(name = clean, icon = icon, colorHex = colorHex, kind = kind, isDefault = false)
            )
            onCreated?.invoke(id)
            emitToast("Created category $clean")
        }
    }

    // ---- Plan (Buy, To-do, Reminders) ----

    fun saveBuyItem(item: BuyItemEntity, sourceInboxId: Long?) {
        viewModelScope.launch {
            val isNew = item.id == 0L
            val id = repo.saveBuyItem(item)
            if (sourceInboxId != null) {
                repo.getInboxItem(sourceInboxId)?.let {
                    repo.updateInboxItem(it.copy(status = InboxStatus.CONFIRMED, updatedAt = System.currentTimeMillis()))
                }
            }
            closeAddSheet()
            emitToast(if (isNew) "Added to Buy list" else "Updated Buy item", actionLabel = if (isNew) "Undo" else null) {
                viewModelScope.launch { repo.deleteBuyItem(id) }
            }
        }
    }

    fun toggleBuyItem(item: BuyItemEntity) {
        viewModelScope.launch {
            val updated = item.copy(done = !item.done)
            repo.saveBuyItem(updated)
            if (updated.done) {
                emitToast("Marked \"${item.name}\" bought", actionLabel = "Undo") {
                    viewModelScope.launch { repo.saveBuyItem(item) }
                }
            }
        }
    }

    fun deleteBuyItem(item: BuyItemEntity) {
        viewModelScope.launch {
            repo.deleteBuyItem(item.id)
            emitToast("Deleted \"${item.name}\"", actionLabel = "Undo") {
                viewModelScope.launch { repo.saveBuyItem(item.copy(id = 0L)) }
            }
        }
    }

    fun quickAddBuyItem(name: String, dueType: String = BuyDueType.TODAY) {
        val clean = name.trim()
        if (clean.isEmpty()) return
        viewModelScope.launch {
            val id = repo.saveBuyItem(BuyItemEntity(name = clean, dueType = dueType))
            emitToast("Added \"$clean\"", actionLabel = "Undo") {
                viewModelScope.launch { repo.deleteBuyItem(id) }
            }
        }
    }

    fun quickAddTodo(title: String, dueEpochDay: Long? = DateUtils.todayEpochDay()) {
        val clean = title.trim()
        if (clean.isEmpty()) return
        viewModelScope.launch {
            val id = repo.saveTodo(TodoEntity(title = clean, dueEpochDay = dueEpochDay))
            emitToast("Added \"$clean\"", actionLabel = "Undo") {
                viewModelScope.launch { repo.deleteTodo(id) }
            }
        }
    }

    fun saveTodo(todo: TodoEntity, sourceInboxId: Long?) {
        viewModelScope.launch {
            val isNew = todo.id == 0L
            val id = repo.saveTodo(todo)
            if (sourceInboxId != null) {
                repo.getInboxItem(sourceInboxId)?.let {
                    repo.updateInboxItem(it.copy(status = InboxStatus.CONFIRMED, updatedAt = System.currentTimeMillis()))
                }
            }
            closeAddSheet()
            emitToast(if (isNew) "Added to-do" else "Updated to-do", actionLabel = if (isNew) "Undo" else null) {
                viewModelScope.launch { repo.deleteTodo(id) }
            }
        }
    }

    fun toggleTodo(todo: TodoEntity) {
        viewModelScope.launch {
            val updated = todo.copy(done = !todo.done)
            repo.saveTodo(updated)
            if (updated.done) {
                emitToast("Completed \"${todo.title}\"", actionLabel = "Undo") {
                    viewModelScope.launch { repo.saveTodo(todo) }
                }
            }
        }
    }

    fun deleteTodo(todo: TodoEntity) {
        viewModelScope.launch {
            repo.deleteTodo(todo.id)
            emitToast("Deleted \"${todo.title}\"", actionLabel = "Undo") {
                viewModelScope.launch { repo.saveTodo(todo.copy(id = 0L)) }
            }
        }
    }

    fun saveReminder(reminder: ReminderEntity, sourceInboxId: Long?) {
        viewModelScope.launch {
            val isNew = reminder.id == 0L
            val id = repo.saveReminder(reminder)
            scheduler.schedule(reminder.copy(id = id))
            if (sourceInboxId != null) {
                repo.getInboxItem(sourceInboxId)?.let {
                    repo.updateInboxItem(it.copy(status = InboxStatus.CONFIRMED, updatedAt = System.currentTimeMillis()))
                }
            }
            closeAddSheet()
            val whenStr = "${DateUtils.formatShortDate(reminder.epochDay)} at ${DateUtils.formatTime12h(reminder.timeOfDay)}"
            val msg = when {
                !hasNotificationPermission() -> "Reminder saved ($whenStr) — enable Notifications in Settings"
                isNew -> "Reminder set for $whenStr"
                else -> "Reminder updated ($whenStr)"
            }
            emitToast(msg, actionLabel = if (isNew) "Undo" else null) {
                viewModelScope.launch {
                    repo.deleteReminder(id)
                    scheduler.cancel(id)
                }
            }
        }
    }

    fun toggleReminder(reminder: ReminderEntity) {
        if (!reminder.done && reminder.repeat != ReminderRepeat.NONE) {
            _uiState.update { it.copy(pendingCompleteReminder = reminder) }
            return
        }
        executeToggleReminder(reminder = reminder, scheduleNext = false)
    }

    fun confirmCompleteRecurringReminder(scheduleNext: Boolean) {
        val reminder = _uiState.value.pendingCompleteReminder ?: return
        _uiState.update { it.copy(pendingCompleteReminder = null) }
        executeToggleReminder(reminder = reminder, scheduleNext = scheduleNext)
    }

    fun dismissCompleteRecurringReminder() {
        _uiState.update { it.copy(pendingCompleteReminder = null) }
    }

    private fun executeToggleReminder(reminder: ReminderEntity, scheduleNext: Boolean) {
        viewModelScope.launch {
            val result = repo.toggleReminderCompletion(reminder, scheduleNext = scheduleNext)
            val updated = result.updatedReminder
            container.notifications.cancelReminderNotifications(reminder.id)
            if (updated.done) scheduler.cancel(updated.id) else scheduler.schedule(updated)
            val toastText = when {
                result.createdHistoryId != null ->
                    "Saved to history · Next on ${DateUtils.formatShortDate(updated.epochDay)}"
                updated.done && reminder.repeat != ReminderRepeat.NONE ->
                    "Completed \"${reminder.title}\" (no next repeat)"
                updated.done -> "Completed \"${reminder.title}\""
                else -> "Reopened reminder"
            }
            emitToast(toastText, actionLabel = "Undo") {
                viewModelScope.launch {
                    repo.undoReminderToggle(reminder, result.createdHistoryId)
                    if (reminder.done) scheduler.cancel(reminder.id) else scheduler.schedule(reminder)
                }
            }
        }
    }

    fun deleteReminder(reminder: ReminderEntity) {
        viewModelScope.launch {
            repo.deleteReminder(reminder.id)
            scheduler.cancel(reminder.id)
            container.notifications.cancelReminderNotifications(reminder.id)
            emitToast("Deleted reminder", actionLabel = "Undo") {
                viewModelScope.launch {
                    val newId = repo.saveReminder(reminder.copy(id = 0L))
                    scheduler.schedule(reminder.copy(id = newId))
                }
            }
        }
    }

    // ---- Accounts, Categories, Budgets, Settings ----

    fun saveAccount(account: AccountEntity) {
        viewModelScope.launch {
            val savedId = if (account.id == 0L) {
                repo.insertAccount(account)
            } else {
                repo.updateAccount(account)
                account.id
            }
            scheduler.scheduleCreditCardDueAlerts(container.db)
            val cleanLast4 = SmsEditRuleCodec.normalizeLast4(account.last4)
            val backfilledCount = if (cleanLast4 != null) {
                withContext(Dispatchers.IO) {
                    val savedAcc = container.db.accountDao().getById(savedId) ?: account.copy(id = savedId)
                    val updated = container.smsProcessorPipeline.applyLearnedAccountToPendingInbox(
                        account = savedAcc,
                        sender = "",
                        last4 = cleanLast4
                    )
                    if (updated > 0) {
                        container.smsProcessorPipeline.refreshDailySummaryNotification()
                    }
                    updated
                }
            } else 0
            val msg = if (backfilledCount > 0) {
                "Account saved · updated $backfilledCount matching SMS in Inbox"
            } else {
                "Account saved"
            }
            emitToast(msg)
        }
    }

    fun archiveOrDeleteAccount(account: AccountEntity) {
        viewModelScope.launch {
            if (repo.canDeleteAccount(account.id)) {
                repo.deleteAccount(account)
                emitToast("Deleted ${account.name}")
            } else {
                repo.updateAccount(account.copy(archived = !account.archived))
                emitToast(if (!account.archived) "Archived ${account.name} (in use)" else "Restored ${account.name}")
            }
        }
    }

    fun saveCategory(category: CategoryEntity) {
        viewModelScope.launch {
            if (category.id == 0L) repo.insertCategory(category) else repo.updateCategory(category)
            emitToast("Category saved")
        }
    }

    fun deleteOrReassignCategory(category: CategoryEntity, reassignToId: Long?) {
        viewModelScope.launch {
            val count = repo.countCategoryUsage(category.id)
            if (count > 0 && reassignToId == null) {
                emitToast("Category is in use by $count entries — pick a category to reassign first.")
                return@launch
            }
            if (category.isDefault && count > 0) {
                emitToast("Default categories in use cannot be deleted; rename it instead.")
                return@launch
            }
            repo.deleteCategory(category, reassignToId)
            emitToast("Deleted ${category.name}")
        }
    }

    fun setBudget(categoryId: Long, limitPaise: Long) {
        viewModelScope.launch {
            repo.upsertBudget(categoryId, limitPaise)
            emitToast(if (limitPaise > 0L) "Budget saved" else "Budget removed")
        }
    }

    fun toggleRecurringRule(rule: RecurringRuleEntity) {
        viewModelScope.launch {
            repo.saveRecurringRule(rule.copy(active = !rule.active))
        }
    }

    fun deleteRecurringRule(ruleId: Long) {
        viewModelScope.launch {
            repo.deleteRecurringRule(ruleId)
            emitToast("Recurring rule removed")
        }
    }

    fun setThemeMode(mode: ThemeMode) = viewModelScope.launch { prefsRepo.setThemeMode(mode) }
    fun setAppColorTheme(colorTheme: AppColorTheme) = viewModelScope.launch { prefsRepo.setAppColorTheme(colorTheme) }
    fun setColorThemeMode(mode: ColorThemeMode) = viewModelScope.launch { prefsRepo.setColorThemeMode(mode) }
    fun setAppFont(font: com.example.ui.theme.AppFont) = viewModelScope.launch { prefsRepo.setAppFont(font) }
    fun setAppFontSize(fontSize: com.example.ui.theme.AppFontSize) = viewModelScope.launch { prefsRepo.setAppFontSize(fontSize) }
    fun setAppLockEnabled(enabled: Boolean) = viewModelScope.launch { prefsRepo.setAppLockEnabled(enabled) }
    fun setLockTimeout(timeout: LockTimeout) = viewModelScope.launch { prefsRepo.setLockTimeout(timeout) }
    fun setDefaultReminderTime(time: String) = viewModelScope.launch { prefsRepo.setDefaultReminderTime(time) }
    fun setDefaultNotifyDayBefore(enabled: Boolean) = viewModelScope.launch { prefsRepo.setDefaultNotifyDayBefore(enabled) }
    fun setBudgetAlertsEnabled(enabled: Boolean) = viewModelScope.launch { prefsRepo.setBudgetAlertsEnabled(enabled) }
    fun setTimeZoneMode(mode: AppTimeZoneMode) = viewModelScope.launch {
        DateUtils.setTimeZoneId(mode.zoneId)
        prefsRepo.setTimeZoneMode(mode)
        _uiState.update { it.copy(todayEpochDay = DateUtils.todayEpochDay()) }
        lastTodayNotifSignature = null
        scheduler.rescheduleAll(container.db)
        emitToast("Time zone set to ${DateUtils.appTimeZoneShortLabel()}")
    }
    fun setRepeatPendingAlertsEnabled(enabled: Boolean) = viewModelScope.launch {
        prefsRepo.setRepeatPendingAlertsEnabled(enabled)
        lastTodayNotifSignature = null
        if (!enabled) {
            scheduler.cancelPendingTasksRepeatAlarm()
        }
        val state = _uiState.value
        container.notifications.updateTodayTasksNotification(
            reminders = state.reminders,
            todos = state.todos,
            buyItems = state.buyItems,
            alertUser = false,
            repeatEnabled = enabled
        )
    }
    fun setCustomGeminiApiKey(apiKey: String) = viewModelScope.launch {
        val clean = apiKey.trim()
        prefsRepo.setCustomGeminiApiKey(clean)
        _uiState.update { it.copy(apiKeyTestResult = null) }
        emitToast(
            if (clean.isNotEmpty()) "Saved encrypted Gemini API key"
            else "Removed custom key — using built-in AI"
        )
    }

    fun setAiQuickSaveEnabled(enabled: Boolean) = viewModelScope.launch {
        prefsRepo.setAiQuickSaveEnabled(enabled)
    }

    fun setAiHybridLocalEnabled(enabled: Boolean) = viewModelScope.launch {
        prefsRepo.setAiHybridLocalEnabled(enabled)
    }

    fun setAiModelTier(tier: AiModelTier) = viewModelScope.launch {
        prefsRepo.setAiModelTier(tier)
    }

    fun setCustomAiModelId(modelId: String) = viewModelScope.launch {
        prefsRepo.setCustomAiModelId(modelId)
    }

    fun testGeminiApiKey(draftKey: String) {
        viewModelScope.launch {
            if (!container.connectivity.checkOnlineNow()) {
                _uiState.update {
                    it.copy(
                        isTestingApiKey = false,
                        apiKeyTestResult = ApiKeyTestResult(false, "No internet connection.")
                    )
                }
                return@launch
            }
            _uiState.update { it.copy(isTestingApiKey = true, apiKeyTestResult = null) }
            val result = withContext(Dispatchers.IO) {
                container.commandParser.testConnection(draftKey.trim().ifBlank { null })
            }
            _uiState.update { it.copy(isTestingApiKey = false, apiKeyTestResult = result) }
        }
    }

    fun clearApiKeyTestResult() {
        _uiState.update { it.copy(apiKeyTestResult = null) }
    }

    // ---- Ask Your Data (AI-06) & Monthly Brief (AI-07) ----

    fun openAskDataSheet(initialQuery: String = "", fromComposer: Boolean = false) {
        _uiState.update {
            it.copy(
                showAskDataSheet = true,
                askDataInitialQuery = initialQuery,
                askDataFromComposer = fromComposer,
                askDataError = null,
                askDataAnswer = if (initialQuery.isBlank()) it.askDataAnswer else null
            )
        }
    }

    fun closeAskDataSheet() {
        askDataJob?.cancel()
        askDataJob = null
        _uiState.update {
            it.copy(
                showAskDataSheet = false,
                askDataLoading = false,
                askDataFromComposer = false
            )
        }
    }

    fun submitQuestionAsEntry(rawText: String) {
        closeAskDataSheet()
        submitComposer(rawText, isVoice = false, allowQuestionAutoRoute = false)
    }

    fun askYourData(question: String) {
        val clean = question.trim()
        if (clean.isEmpty()) return
        askDataJob?.cancel()
        askDataJob = viewModelScope.launch {
            try {
                if (_uiState.value.prefs.offlineOnlyMode) {
                    _uiState.update {
                        it.copy(
                            askDataLoading = false,
                            askDataError = "Offline-only AI mode is enabled in Settings. Turn it off to ask cloud Gemini about your data."
                        )
                    }
                    return@launch
                }
                if (!container.connectivity.checkOnlineNow()) {
                    _uiState.update {
                        it.copy(
                            askDataLoading = false,
                            askDataError = "You are offline. Connect to the internet to ask AI about your data."
                        )
                    }
                    return@launch
                }
                _uiState.update {
                    it.copy(
                        askDataInitialQuery = clean,
                        askDataLoading = true,
                        askDataError = null
                    )
                }
                val result = withContext(Dispatchers.IO) {
                    val snapshot = LocalDataSnapshotBuilder.buildSnapshotJson(container.db)
                    container.aiAssistant.askYourData(clean, snapshot)
                }
                result.fold(
                    onSuccess = { answer ->
                        _uiState.update {
                            it.copy(askDataLoading = false, askDataAnswer = answer, askDataError = null)
                        }
                    },
                    onFailure = { err ->
                        _uiState.update {
                            it.copy(
                                askDataLoading = false,
                                askDataError = err.localizedMessage ?: "Couldn't answer right now."
                            )
                        }
                    }
                )
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                Log.e(TAG, "Ask Your Data failed unexpectedly", t)
                _uiState.update {
                    it.copy(
                        askDataLoading = false,
                        askDataError = t.localizedMessage ?: "Something went wrong while checking your data."
                    )
                }
            }
        }
    }

    fun refreshMonthlyBrief() {
        viewModelScope.launch {
            try {
                if (_uiState.value.prefs.offlineOnlyMode) {
                    _uiState.update {
                        it.copy(
                            isGeneratingBrief = false,
                            monthlyBriefError = "Offline-only AI mode is enabled in Settings."
                        )
                    }
                    return@launch
                }
                if (!container.connectivity.checkOnlineNow()) {
                    _uiState.update {
                        it.copy(
                            isGeneratingBrief = false,
                            monthlyBriefError = "You are offline. Connect to refresh your brief."
                        )
                    }
                    return@launch
                }
                _uiState.update { it.copy(isGeneratingBrief = true, monthlyBriefError = null) }
                val monthKey = DateUtils.formatMonthKey(DateUtils.todayEpochDay())
                val result = withContext(Dispatchers.IO) {
                    val snapshot = LocalDataSnapshotBuilder.buildSnapshotJson(container.db)
                    container.aiAssistant.generateMonthlyBrief(monthKey, snapshot)
                }
                result.fold(
                    onSuccess = { brief ->
                        prefsRepo.saveMonthlyBriefCacheJson(brief.toJson())
                        _uiState.update {
                            it.copy(
                                isGeneratingBrief = false,
                                monthlyBrief = brief,
                                monthlyBriefError = null
                            )
                        }
                    },
                    onFailure = { err ->
                        _uiState.update {
                            it.copy(
                                isGeneratingBrief = false,
                                monthlyBriefError = err.localizedMessage ?: "Couldn't generate brief right now."
                            )
                        }
                    }
                )
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                Log.e(TAG, "Monthly brief generation failed unexpectedly", t)
                _uiState.update {
                    it.copy(
                        isGeneratingBrief = false,
                        monthlyBriefError = t.localizedMessage ?: "Something went wrong while generating your brief."
                    )
                }
            }
        }
    }

    fun markPermissionsPromptShown() = viewModelScope.launch { prefsRepo.setPermissionsPromptShown(true) }

    fun openExportSheet(open: Boolean) = _uiState.update { it.copy(showExportSheet = open) }
    fun selectPerson(personId: Long?) = _uiState.update { it.copy(selectedPersonId = personId) }
    fun setMoneyAccountFilter(accountId: Long?) = _uiState.update { it.copy(moneyFilterAccountId = accountId) }
    fun requestMoneyView(
        subTab: Int = 0,
        dayFilter: Long? = null,
        typeFilter: String? = null,
        rangeIndex: Int? = null
    ) = _uiState.update {
        it.copy(
            moneyNavRequest = MoneyNavRequest(
                subTab = subTab,
                dayFilter = dayFilter,
                typeFilter = typeFilter,
                rangeIndex = rangeIndex
            )
        )
    }
    fun clearMoneyNavRequest() = _uiState.update { it.copy(moneyNavRequest = null) }

    // ---- Export & Backup ----

    fun exportExcel(startEpochDay: Long?, endEpochDay: Long?) {
        viewModelScope.launch {
            _uiState.update { it.copy(isExporting = true) }
            try {
                val file = withContext(Dispatchers.IO) {
                    container.excelExporter.export(startEpochDay, endEpochDay)
                }
                shareFile(
                    file = file,
                    mimeType = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                    title = "Export xTrack Excel"
                )
                _uiState.update { it.copy(showExportSheet = false) }
            } catch (e: Exception) {
                Log.e(TAG, "Excel export failed", e)
                emitToast("Export failed: ${e.localizedMessage ?: "unknown error"}")
            } finally {
                _uiState.update { it.copy(isExporting = false) }
            }
        }
    }

    fun inspectBackupJson(rawJson: String): BackupPreview = JsonBackupManager.inspectBackup(rawJson)

    fun exportJsonBackup(includeRewardCodes: Boolean = true, codesPassphrase: String? = null) {
        viewModelScope.launch {
            _uiState.update { it.copy(isExporting = true) }
            try {
                val cleanPass = codesPassphrase?.takeIf { it.isNotEmpty() }
                val file = withContext(Dispatchers.IO) {
                    container.jsonBackupManager.exportToFile(
                        includeRewardCodes = includeRewardCodes,
                        codesPassphrase = cleanPass
                    )
                }
                shareFile(file = file, mimeType = "application/json", title = "Share xTrack JSON backup")
                emitToast(
                    when {
                        includeRewardCodes && cleanPass != null -> "Backup ready (reward codes AES-encrypted)"
                        includeRewardCodes -> "Backup ready to share (includes reward codes)"
                        else -> "Backup ready to share"
                    }
                )
            } catch (e: Exception) {
                Log.e(TAG, "JSON export failed", e)
                emitToast("Backup failed: ${e.localizedMessage ?: "unknown error"}")
            } finally {
                _uiState.update { it.copy(isExporting = false) }
            }
        }
    }

    fun importJsonBackup(rawJson: String, replaceAll: Boolean, codesPassphrase: String? = null) {
        viewModelScope.launch {
            try {
                val result = withContext(Dispatchers.IO) {
                    container.jsonBackupManager.importFromJson(
                        rawJson = rawJson,
                        replaceAll = replaceAll,
                        codesPassphrase = codesPassphrase
                    )
                }
                repo.ensureDefaultsSeeded()
                val restoredPrefs = prefsRepo.getCurrent()
                DateUtils.setTimeZoneId(restoredPrefs.timeZoneMode.zoneId)
                lastTodayNotifSignature = null
                _uiState.update {
                    it.copy(
                        todayEpochDay = DateUtils.todayEpochDay(),
                        selectedPersonId = null,
                        moneyFilterAccountId = null,
                        pendingCompleteReminder = null,
                        importGeneration = it.importGeneration + 1
                    )
                }
                scheduler.rescheduleAll(container.db)
                container.rewardRepository.rescheduleAlarms()
                val msg = when {
                    replaceAll -> "Restored ${result.importedCount} records from backup"
                    result.skippedDuplicates > 0 ->
                        "Imported ${result.importedCount} new · ${result.skippedDuplicates} duplicates skipped"
                    else -> "Imported ${result.importedCount} records"
                }
                emitToast(msg)
            } catch (e: Exception) {
                Log.e(TAG, "JSON import failed", e)
                emitToast("Import failed: ${e.localizedMessage ?: "could not parse JSON"}")
            }
        }
    }

    private fun shareFile(file: File, mimeType: String, title: String) {
        val app = getApplication<Application>()
        val uri = FileProvider.getUriForFile(app, "${app.packageName}.fileprovider", file)
        _events.tryEmit(UiEvent.ShareFile(uri, mimeType, title))
    }

    fun hasNotificationPermission(): Boolean = container.notifications.hasNotificationPermission()
    fun canScheduleExactAlarms(): Boolean = scheduler.canScheduleExact()

    // ---- SMS Auto Capture (Stage 1+) ----

    fun setSmsAutoCaptureEnabled(enabled: Boolean) {
        viewModelScope.launch {
            prefsRepo.setSmsAutoCaptureEnabled(enabled)
            if (enabled) {
                container.smsProcessorPipeline.ensureStarterTemplatesSeeded()
                emitToast("Auto Capture enabled for bank & UPI SMS")
            } else {
                container.notifications.cancelSmsDailySummaryNotification()
                emitToast("Auto Capture paused")
            }
        }
    }

    fun setSmsAutoSaveThreshold(threshold: Int) {
        viewModelScope.launch {
            prefsRepo.setSmsAutoSaveThreshold(threshold.coerceIn(50, 100))
        }
    }

    fun markSmsPermissionPromptShown() {
        viewModelScope.launch { prefsRepo.setSmsPermissionPromptShown(true) }
    }

    fun toggleTrackedSender(pattern: String) {
        viewModelScope.launch {
            val rules = SmsTrackedSenderCodec.decode(_uiState.value.prefs.smsTrackedSendersJson)
            val updated = rules.map { rule ->
                if (rule.pattern.equals(pattern, ignoreCase = true)) rule.copy(enabled = !rule.enabled) else rule
            }
            prefsRepo.setSmsTrackedSendersJson(SmsTrackedSenderCodec.encode(updated))
        }
    }

    fun addCustomTrackedSender(pattern: String, displayName: String) {
        val cleanPat = pattern.trim().uppercase()
        if (cleanPat.isEmpty()) return
        val cleanLabel = displayName.trim().ifBlank { cleanPat }
        viewModelScope.launch {
            val rules = SmsTrackedSenderCodec.decode(_uiState.value.prefs.smsTrackedSendersJson)
            val filtered = rules.filterNot { it.pattern.equals(cleanPat, ignoreCase = true) }
            val updated = filtered + TrackedSenderRule(pattern = cleanPat, displayName = cleanLabel, enabled = true)
            prefsRepo.setSmsTrackedSendersJson(SmsTrackedSenderCodec.encode(updated))
            emitToast("Added tracked sender $cleanPat")
        }
    }

    fun removeTrackedSender(pattern: String) {
        viewModelScope.launch {
            val rules = SmsTrackedSenderCodec.decode(_uiState.value.prefs.smsTrackedSendersJson)
            val updated = rules.filterNot { it.pattern.equals(pattern, ignoreCase = true) }
            prefsRepo.setSmsTrackedSendersJson(SmsTrackedSenderCodec.encode(updated))
        }
    }

    fun undoAutoSavedSmsTx(txId: Long) {
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) {
                container.smsProcessorPipeline.undoAutoSavedTransaction(txId)
            }
            if (ok) {
                emitToast("Reverted auto-saved SMS transaction")
            }
        }
    }

    fun confirmSmsInboxQuick(inboxItemId: Long) {
        viewModelScope.launch {
            val savedId = withContext(Dispatchers.IO) {
                container.smsProcessorPipeline.confirmSmsInboxQuick(inboxItemId)
            }
            if (savedId != null) {
                emitToast("Saved SMS transaction", actionLabel = "Undo") {
                    viewModelScope.launch {
                        container.smsProcessorPipeline.undoAutoSavedTransaction(savedId)
                    }
                }
            } else {
                val item = repo.getInboxItem(inboxItemId)
                if (item != null) {
                    if (item.status == InboxStatus.UNPARSED) {
                        fileInboxManually(item)
                    } else {
                        openReviewForInbox(item)
                    }
                }
            }
        }
    }

    fun openSourceSmsById(smsId: Long) {
        viewModelScope.launch {
            val raw = _uiState.value.smsRawLogs.firstOrNull { it.id == smsId }
                ?: withContext(Dispatchers.IO) { container.db.smsRawDao().getById(smsId) }
            if (raw != null) {
                _uiState.update { it.copy(viewingSourceSms = raw) }
            } else {
                emitToast("Original SMS text is no longer stored")
            }
        }
    }

    fun dismissSourceSmsPreview() {
        _uiState.update { it.copy(viewingSourceSms = null) }
    }

    fun wipeRawSmsHistory() {
        viewModelScope.launch {
            val removed = withContext(Dispatchers.IO) {
                container.smsProcessorPipeline.wipeAllRawSms()
            }
            emitToast("Cleared $removed raw SMS logs (saved transactions kept)")
        }
    }

    fun resolveSmsP2pChoice(inboxItemId: Long, choice: String) {
        viewModelScope.launch {
            val createdId = withContext(Dispatchers.IO) {
                container.smsProcessorPipeline.confirmSmsP2pChoice(inboxItemId, choice)
            }
            if (createdId != null) {
                val label = when (choice) {
                    com.example.data.local.MerchantMemoryType.LEDGER_LEND -> "Saved to People Ledger (Lent) & remembered"
                    com.example.data.local.MerchantMemoryType.LEDGER_BORROW -> "Saved to People Ledger (Borrowed) & remembered"
                    else -> "Saved transaction & remembered payee"
                }
                emitToast(label)
            } else {
                repo.getInboxItem(inboxItemId)?.let { openReviewForInbox(it) }
            }
        }
    }

    fun deleteMerchantMemory(merchantKey: String) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                container.smsEditLearner.deleteRulesForMerchantKey(merchantKey)
            }
            emitToast("Removed learned merchant rule")
        }
    }

    fun deleteSmsEditRule(ruleId: String) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                container.smsEditLearner.deleteRuleById(ruleId)
            }
            emitToast("Removed learned edit rule")
        }
    }

    fun deleteSmsRulesBulk(ruleIds: Set<String>, merchantKeys: Set<String>) {
        val total = ruleIds.size + merchantKeys.size
        if (total == 0) return
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                container.smsEditLearner.deleteRulesBulk(ruleIds, merchantKeys)
            }
            emitToast(if (total == 1) "Removed 1 learned rule" else "Removed $total learned rules")
        }
    }

    fun deleteSmsTransactionsBulk(txIds: Set<Long>) {
        if (txIds.isEmpty()) return
        viewModelScope.launch {
            val snapshots = withContext(Dispatchers.IO) {
                val removed = mutableListOf<Triple<TransactionEntity, List<ExpenseItemEntity>, String?>>()
                container.db.withTransaction {
                    for (txId in txIds) {
                        val tx = container.db.transactionDao().getById(txId) ?: continue
                        val items = container.db.expenseItemDao().getForTransaction(txId)
                        val priorStatus = tx.smsId?.let { sId ->
                            container.db.smsRawDao().getById(sId)?.processedStatus
                        }
                        removed.add(Triple(tx, items, priorStatus))
                        container.db.expenseItemDao().deleteForTransaction(txId)
                        container.db.transactionDao().deleteById(txId)
                        tx.smsId?.let { sId ->
                            container.db.smsRawDao().updateStatus(sId, SmsProcessStatus.UNDONE)
                        }
                    }
                }
                container.smsProcessorPipeline.refreshDailySummaryNotification()
                removed
            }
            if (snapshots.isEmpty()) return@launch
            val label = if (snapshots.size == 1) "Deleted 1 SMS transaction" else "Deleted ${snapshots.size} SMS transactions"
            emitToast(label, actionLabel = "Undo", durationMs = 9_000L) {
                viewModelScope.launch {
                    withContext(Dispatchers.IO) {
                        container.db.withTransaction {
                            for ((tx, items, priorStatus) in snapshots) {
                                val newId = container.db.transactionDao().insert(tx)
                                if (items.isNotEmpty()) {
                                    container.db.expenseItemDao().insertAll(
                                        items.map { it.copy(id = 0L, transactionId = newId) }
                                    )
                                }
                                val sId = tx.smsId
                                if (sId != null && !priorStatus.isNullOrBlank()) {
                                    container.db.smsRawDao().updateStatus(sId, priorStatus)
                                }
                            }
                        }
                        container.smsProcessorPipeline.refreshDailySummaryNotification()
                    }
                }
            }
        }
    }

    fun resolveSmsUnknownAccount(
        inboxItemId: Long,
        existingAccountId: Long?,
        newAccountName: String?,
        newAccountType: String?,
        last4: String?
    ) {
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                container.smsProcessorPipeline.linkOrCreateAccountAndConfirmInbox(
                    inboxItemId = inboxItemId,
                    existingAccountId = existingAccountId,
                    newAccountName = newAccountName,
                    newAccountType = newAccountType,
                    last4 = last4
                )
            }
            val savedId = result.savedId
            if (savedId != null) {
                val accLabel = result.accountName ?: if (!last4.isNullOrBlank()) "••$last4" else "account"
                val msg = if (result.updatedPendingCount > 0) {
                    "Linked $accLabel · updated ${result.updatedPendingCount} other SMS in Inbox"
                } else {
                    "Linked $accLabel & saved · remembered for similar SMS"
                }
                emitToast(msg, actionLabel = "Undo", durationMs = 8_000L) {
                    viewModelScope.launch {
                        container.smsProcessorPipeline.undoAutoSavedTransaction(savedId)
                    }
                }
            } else {
                repo.getInboxItem(inboxItemId)?.let { openReviewForInbox(it) }
            }
        }
    }

    fun openHistoricalSmsScan() {
        _uiState.update {
            it.copy(
                showHistoricalScanSheet = true,
                isScanningHistoricalPreview = false,
                historicalScanPreview = null,
                historicalScanProgress = null,
                historicalScanError = null
            )
        }
    }

    fun closeHistoricalSmsScan() {
        val currentProg = _uiState.value.historicalScanProgress
        if (currentProg != null && !currentProg.isFinished) return
        _uiState.update {
            it.copy(
                showHistoricalScanSheet = false,
                isScanningHistoricalPreview = false,
                historicalScanPreview = null,
                historicalScanProgress = null,
                historicalScanError = null
            )
        }
    }

    fun resetHistoricalSmsPreview() {
        _uiState.update {
            it.copy(
                isScanningHistoricalPreview = false,
                historicalScanPreview = null,
                historicalScanProgress = null,
                historicalScanError = null
            )
        }
    }

    fun previewHistoricalSms(monthsBack: Int) {
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isScanningHistoricalPreview = true,
                    historicalScanError = null,
                    historicalScanProgress = null
                )
            }
            try {
                val preview = container.smsHistoricalScanner.preview(monthsBack)
                _uiState.update {
                    it.copy(
                        isScanningHistoricalPreview = false,
                        historicalScanPreview = preview
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                Log.e(TAG, "Historical SMS preview failed", t)
                _uiState.update {
                    it.copy(
                        isScanningHistoricalPreview = false,
                        historicalScanError = t.localizedMessage ?: "Couldn't read SMS inbox."
                    )
                }
            }
        }
    }

    fun previewHistoricalSmsCustom(startEpochDay: Long, endEpochDay: Long) {
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isScanningHistoricalPreview = true,
                    historicalScanError = null,
                    historicalScanProgress = null
                )
            }
            try {
                val preview = container.smsHistoricalScanner.previewCustomRange(startEpochDay, endEpochDay)
                _uiState.update {
                    it.copy(
                        isScanningHistoricalPreview = false,
                        historicalScanPreview = preview
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                Log.e(TAG, "Custom historical SMS preview failed", t)
                _uiState.update {
                    it.copy(
                        isScanningHistoricalPreview = false,
                        historicalScanError = t.localizedMessage ?: "Couldn't read SMS inbox."
                    )
                }
            }
        }
    }

    fun previewHistoricalSmsCustomDateTime(startMillis: Long, endMillis: Long) {
        historicalScanJob?.cancel()
        historicalScanJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isScanningHistoricalPreview = true,
                    historicalScanError = null,
                    historicalScanProgress = null
                )
            }
            try {
                val preview = container.smsHistoricalScanner.previewCustomDateTimeRange(startMillis, endMillis)
                _uiState.update {
                    it.copy(
                        isScanningHistoricalPreview = false,
                        historicalScanPreview = preview
                    )
                }
            } catch (e: CancellationException) {
                _uiState.update { it.copy(isScanningHistoricalPreview = false) }
                throw e
            } catch (t: Throwable) {
                Log.e(TAG, "Custom date-time SMS preview failed", t)
                _uiState.update {
                    it.copy(
                        isScanningHistoricalPreview = false,
                        historicalScanError = t.localizedMessage ?: "Couldn't read SMS inbox."
                    )
                }
            }
        }
    }

    fun cancelHistoricalSmsScan() {
        historicalScanJob?.cancel()
        historicalScanJob = null
        _uiState.update {
            it.copy(
                isScanningHistoricalPreview = false,
                historicalScanProgress = it.historicalScanProgress?.copy(
                    phase = "Scan cancelled",
                    isFinished = true
                )
            )
        }
    }

    fun startHistoricalSmsImport(allowGeminiFallback: Boolean) {
        val preview = _uiState.value.historicalScanPreview ?: return
        historicalScanJob?.cancel()
        historicalScanJob = viewModelScope.launch {
            _uiState.update { it.copy(historicalScanError = null) }
            try {
                val finalProgress = container.smsHistoricalScanner.importBatch(
                    preview = preview,
                    allowGeminiFallback = allowGeminiFallback
                ) { prog ->
                    _uiState.update { it.copy(historicalScanProgress = prog) }
                }
                _uiState.update { it.copy(historicalScanProgress = finalProgress) }
                emitToast(
                    "Queued ${finalProgress.needsReview} SMS drafts in Inbox"
                )
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                Log.e(TAG, "Historical SMS import failed", t)
                _uiState.update {
                    it.copy(
                        historicalScanError = t.localizedMessage ?: "Import failed.",
                        historicalScanProgress = it.historicalScanProgress?.copy(isFinished = true)
                    )
                }
            }
        }
    }

    fun bulkApproveSmsInbox(ids: Set<Long>) {
        if (ids.isEmpty()) return
        viewModelScope.launch {
            val count = withContext(Dispatchers.IO) {
                container.smsProcessorPipeline.bulkApproveInbox(ids)
            }
            emitToast(
                if (count == 0) "No ready items could be auto-approved (check account/P2P)"
                else "Approved $count SMS draft${if (count == 1) "" else "s"}"
            )
        }
    }

    fun netRefundInboxItem(inboxId: Long, originalTxId: Long) {
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) {
                container.smsProcessorPipeline.netRefundInboxItem(inboxId, originalTxId)
            }
            emitToast(
                if (ok) "Refund netted off against original expense"
                else "Couldn't find original expense to net off"
            )
        }
    }

    fun rescueDroppedSms(smsId: Long) {
        viewModelScope.launch {
            val outcome = withContext(Dispatchers.IO) {
                container.smsProcessorPipeline.rescueDroppedSms(smsId)
            }
            emitToast(
                when (outcome) {
                    is com.example.domain.sms.SmsProcessOutcome.NeedsReview -> "Rescued SMS → queued in Inbox"
                    else -> "Rescued SMS (${outcome::class.simpleName})"
                }
            )
        }
    }

    fun runSmsCatchUpNow() {
        SmsCatchUpWorker.enqueueNow(getApplication())
        emitToast("Checking for any missed SMS in background…")
    }

    suspend fun parsePreviewForTester(sender: String, body: String): TesterPreviewResult =
        withContext(Dispatchers.IO) {
            container.smsProcessorPipeline.parsePreviewForTester(sender, body)
        }

    fun updateSmsEditRule(rule: SmsEditRule) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                container.smsEditLearner.updateRule(rule)
            }
            emitToast("Updated learned rule")
        }
    }

    fun setTemplateEnabled(templateId: Long, enabled: Boolean) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                container.smsProcessorPipeline.setTemplateEnabled(templateId, enabled)
            }
        }
    }

    fun deleteTemplate(templateId: Long) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                container.smsProcessorPipeline.deleteTemplate(templateId)
            }
            emitToast("Deleted template")
        }
    }

    fun setSmsNotificationCaptureEnabled(enabled: Boolean) {
        viewModelScope.launch {
            prefsRepo.setSmsNotificationCaptureEnabled(enabled)
            emitToast(if (enabled) "UPI/Bank notification capture enabled" else "Notification capture paused")
        }
    }

    // ---- Smart Insights, Offline Mode & Interactive Nudges ----

    fun setOfflineOnlyMode(enabled: Boolean) = viewModelScope.launch {
        prefsRepo.setOfflineOnlyMode(enabled)
        emitToast(
            if (enabled) "Offline-only AI enabled — zero network calls"
            else "Cloud Gemini parsing re-enabled"
        )
    }

    fun setVoiceLanguageTag(tag: String) = viewModelScope.launch {
        prefsRepo.setVoiceLanguageTag(tag)
    }

    fun setMonthlyIncomeHintPaise(paise: Long) = viewModelScope.launch {
        prefsRepo.setMonthlyIncomeHintPaise(paise)
        emitToast(
            if (paise > 0L) "Saved monthly income hint for work-hours view"
            else "Cleared monthly income hint"
        )
    }

    fun toggleNotificationAllowlistPackage(pkg: String) = viewModelScope.launch {
        val current = XTrackNotificationListener.allowedPackagesFromCsv(
            _uiState.value.prefs.notificationAllowlistPackages
        ).toMutableSet()
        if (pkg in current) current.remove(pkg) else current.add(pkg)
        prefsRepo.setNotificationAllowlistPackages(XTrackNotificationListener.encodeAllowlistCsv(current))
    }

    fun dismissSmartNudge(nudgeId: String) {
        viewModelScope.launch {
            val today = _uiState.value.todayEpochDay
            val updated = SmartInsightsEngine.recordDismissedNudgeJson(
                existingJson = _uiState.value.prefs.dismissedNudgesJson,
                nudgeId = nudgeId,
                todayEpochDay = today
            )
            prefsRepo.setDismissedNudgesJson(updated)
        }
    }

    fun openSalaryResetModal() {
        _uiState.update { it.copy(showSalaryResetModal = true) }
    }

    fun dismissSalaryResetModal() {
        _uiState.update { it.copy(showSalaryResetModal = false) }
    }

    fun completeSalaryReset(
        settleCardAmountPaise: Long?,
        fromAccountId: Long?,
        toCardAccountId: Long?
    ) {
        viewModelScope.launch {
            val today = _uiState.value.todayEpochDay
            if (settleCardAmountPaise != null && settleCardAmountPaise > 0L &&
                fromAccountId != null && toCardAccountId != null && fromAccountId != toCardAccountId
            ) {
                repo.saveTransaction(
                    TransactionEntity(
                        type = TransactionType.TRANSFER,
                        amountPaise = settleCardAmountPaise,
                        accountId = fromAccountId,
                        toAccountId = toCardAccountId,
                        payee = "Card bill settlement",
                        note = "Salary-day reset",
                        dateEpochDay = today
                    ),
                    emptyList()
                )
            }
            prefsRepo.setLastSalaryPromptEpochDay(today)
            _uiState.update { it.copy(showSalaryResetModal = false) }
            emitToast("Salary-day reset complete")
        }
    }

    fun openWeeklyResetSheet() {
        _uiState.update { it.copy(showWeeklyResetSheet = true) }
    }

    fun dismissWeeklyResetSheet() {
        _uiState.update { it.copy(showWeeklyResetSheet = false) }
    }

    fun completeWeeklyReset() {
        viewModelScope.launch {
            val today = _uiState.value.todayEpochDay
            prefsRepo.setLastWeeklyResetEpochDay(today)
            _uiState.update { it.copy(showWeeklyResetSheet = false) }
            emitToast("Weekly reset complete — clean slate for next week")
        }
    }

    fun openSubscriptionRadarSheet() {
        _uiState.update { it.copy(showSubscriptionRadarSheet = true) }
    }

    fun dismissSubscriptionRadarSheet() {
        _uiState.update { it.copy(showSubscriptionRadarSheet = false) }
    }

    fun openCooldownDialog(item: BuyItemEntity) {
        _uiState.update { it.copy(activeCooldownItem = item) }
    }

    fun dismissCooldownDialog() {
        _uiState.update { it.copy(activeCooldownItem = null) }
    }

    fun toggleBuyCoolingOff(item: BuyItemEntity, startCooldown: Boolean) {
        viewModelScope.launch {
            val waitUntil = if (startCooldown) {
                System.currentTimeMillis() + 72L * 60L * 60L * 1000L
            } else {
                null
            }
            repo.saveBuyItem(item.copy(impulseWaitUntilMillis = waitUntil))
            _uiState.update { it.copy(activeCooldownItem = null) }
            emitToast(
                if (startCooldown) "Started 72-hour cool-off for \"${item.name}\""
                else "Removed cool-off timer for \"${item.name}\""
            )
        }
    }

    fun snoozeReminderQuick(reminder: ReminderEntity, targetEpochDay: Long, targetTime24h: String) {
        viewModelScope.launch {
            val updated = reminder.copy(
                epochDay = targetEpochDay,
                timeOfDay = targetTime24h,
                done = false
            )
            repo.saveReminder(updated)
            scheduler.schedule(updated)
            container.notifications.cancelReminderNotifications(updated.id)
            emitToast("Snoozed to ${DateUtils.formatRelativeDay(targetEpochDay, _uiState.value.todayEpochDay)} · ${DateUtils.formatTime12h(targetTime24h)}")
        }
    }

    // ---- Home Customization & Minimum Balance Buffer ----

    fun setMinBalanceBufferPaise(paise: Long) = viewModelScope.launch {
        prefsRepo.setMinBalanceBufferPaise(paise)
        emitToast(
            if (paise > 0L) "Minimum balance buffer set to ${MoneyUtils.formatInr(paise)}"
            else "Cleared minimum balance buffer"
        )
    }

    fun setHomeLayoutOrder(order: List<com.example.domain.HomeSectionId>) = viewModelScope.launch {
        prefsRepo.setHomeLayoutOrderCsv(com.example.domain.HomeLayoutCodec.encodeOrder(order))
    }

    fun toggleHomeSectionVisibility(section: com.example.domain.HomeSectionId, visible: Boolean) = viewModelScope.launch {
        if (!section.canHide) return@launch
        val current = com.example.domain.HomeLayoutCodec.decodeHidden(_uiState.value.prefs.homeHiddenSectionsCsv).toMutableSet()
        if (visible) current.remove(section) else current.add(section)
        prefsRepo.setHomeHiddenSectionsCsv(com.example.domain.HomeLayoutCodec.encodeHidden(current))
    }

    fun setHomePreferredSummaryMetric(metric: com.example.domain.HomeSummaryMetric) = viewModelScope.launch {
        prefsRepo.setHomePreferredSummaryMetric(metric.name)
    }

    fun setHomeRecentTxCount(count: Int) = viewModelScope.launch {
        prefsRepo.setHomeRecentTxCount(count)
    }

    fun resetHomeLayoutToDefault() = viewModelScope.launch {
        prefsRepo.resetHomeLayoutToDefault()
        emitToast("Home layout reset to default")
    }
}

