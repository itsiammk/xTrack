package com.example.domain.sms

import androidx.room.withTransaction
import com.example.ai.CommandJsonCodec
import com.example.ai.CommandType
import com.example.ai.ProposedCommand
import com.example.ai.SmsAiParser
import com.example.data.local.AccountEntity
import com.example.data.local.AccountType
import com.example.data.local.CategoryEntity
import com.example.data.local.CategoryKind
import com.example.data.local.InboxInputType
import com.example.data.local.InboxItemEntity
import com.example.data.local.InboxStatus
import com.example.data.local.LedgerKind
import com.example.data.local.MerchantMemoryEntity
import com.example.data.local.MerchantMemoryType
import com.example.data.local.SmsPaymentMode
import com.example.data.local.SmsProcessStatus
import com.example.data.local.SmsRawEntity
import com.example.data.local.TemplateCreator
import com.example.data.local.TransactionEntity
import com.example.data.local.TransactionSource
import com.example.data.local.TransactionType
import com.example.data.local.XTrackDatabase
import com.example.data.prefs.PreferencesRepository
import com.example.domain.InboxPipeline
import com.example.domain.util.DateUtils
import com.example.domain.util.MoneyUtils
import com.example.platform.ConnectivityMonitor
import com.example.platform.NotificationHelper
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

sealed class SmsProcessOutcome {
    data class AutoSaved(val smsId: Long, val txId: Long, val confidence: Int) : SmsProcessOutcome()
    data class NeedsReview(val smsId: Long, val inboxId: Long, val confidence: Int, val reason: String) : SmsProcessOutcome()
    data class Ignored(val smsId: Long, val reason: String) : SmsProcessOutcome()
    data class Skipped(val reason: String) : SmsProcessOutcome()
}

data class LinkAccountResult(
    val savedId: Long?,
    val updatedPendingCount: Int,
    val accountName: String?
)

data class TesterPreviewResult(
    val filterPassed: Boolean,
    val filterReason: String,
    val redactedForAi: String,
    val parsed: ParsedSmsData?,
    val parseSource: String,
    val matchedAccountName: String?,
    val isUnknownAccount: Boolean,
    val matchedCategoryName: String?,
    val commandType: String,
    val appliedRuleLabel: String?,
    val bodySignature: String,
    val ccBillDue: CcBillDueInfo? = null
)

class SmsProcessorPipeline(
    private val db: XTrackDatabase,
    private val prefs: PreferencesRepository,
    private val notifications: NotificationHelper,
    private val inboxPipeline: InboxPipeline,
    private val connectivity: ConnectivityMonitor? = null,
    private val smsAiParser: SmsAiParser? = null,
    private val merchantMemory: MerchantMemoryManager = MerchantMemoryManager(db),
    private val smsEditLearner: SmsEditLearner = SmsEditLearner(db, prefs, merchantMemory)
) {
    private val processMutex = Mutex()

    @Volatile
    private var starterTemplatesChecked = false

    @Volatile
    private var ignoredInsertCounter = 0

    suspend fun ensureStarterTemplatesSeeded() {
        if (starterTemplatesChecked && db.parseTemplateDao().count() > 0) return
        val existingAll = db.parseTemplateDao().getAll()
        val starters = StarterSmsTemplates.defaults()
        if (existingAll.isEmpty()) {
            db.parseTemplateDao().insertAll(starters)
            starterTemplatesChecked = true
            return
        }
        val byKey = existingAll.filter { !it.templateKey.isNullOrBlank() }.associateBy { it.templateKey!! }
        val toInsert = mutableListOf<com.example.data.local.ParseTemplateEntity>()
        for (tpl in starters) {
            val key = tpl.templateKey ?: continue
            val existing = byKey[key]
            if (existing == null) {
                // Avoid duplicating old v1 starter rows that had null templateKey
                val legacySame = existingAll.firstOrNull {
                    it.createdBy == TemplateCreator.STARTER &&
                        it.senderPattern == tpl.senderPattern &&
                        it.regex == tpl.regex
                }
                if (legacySame != null) {
                    db.parseTemplateDao().update(
                        legacySame.copy(
                            templateKey = key,
                            version = tpl.version,
                            fieldMap = tpl.fieldMap
                        )
                    )
                } else {
                    toInsert.add(tpl)
                }
            } else if (existing.createdBy == TemplateCreator.STARTER && existing.version < tpl.version) {
                // Upgrade starter template in-place while preserving hit/miss counters & enabled state
                db.parseTemplateDao().update(
                    existing.copy(
                        senderPattern = tpl.senderPattern,
                        regex = tpl.regex,
                        fieldMap = tpl.fieldMap,
                        version = tpl.version
                    )
                )
            }
        }
        if (toInsert.isNotEmpty()) {
            db.parseTemplateDao().insertAll(toInsert)
        }
        starterTemplatesChecked = true
    }

    /**
     * Always routes parsed bank/UPI SMS or notifications to the Inbox for user review & approval.
     * Gemini HTTP fallback executes OUTSIDE [processMutex] so slow networks never stall local capture.
     */
    suspend fun processIncomingSms(
        sender: String,
        body: String,
        receivedAtMillis: Long,
        requireAutoCaptureEnabled: Boolean = true,
        notifySummary: Boolean = true,
        allowGeminiFallback: Boolean = true,
        simSlot: Int = -1,
        source: String = "LIVE",
        channel: String = "SMS",
        bypassFilter: Boolean = false
    ): SmsProcessOutcome {
        // Phase A (locked, fast local DB + filter + regex)
        val prep = processMutex.withLock {
            prepareLocal(
                sender = sender,
                body = body,
                receivedAtMillis = receivedAtMillis,
                requireAutoCaptureEnabled = requireAutoCaptureEnabled,
                simSlot = simSlot,
                source = source,
                channel = channel,
                bypassFilter = bypassFilter
            )
        }

        if (prep is LocalPrep.Done) {
            return prep.outcome
        }
        val work = prep as LocalPrep.Continue

        // Phase B (UNLOCKED): Optional Gemini fallback only when local regex missed and NOT OTP/ignored
        var parsed = work.localParsed
        var geminiCatSuggestion: String? = null
        var geminiCatIsGuess = true
        var geminiIsLikelyPerson = false
        var geminiConfidenceOverride: Int? = null
        var learnedTemplateCandidate: com.example.data.local.ParseTemplateEntity? = null

        val isOfflineMode = runCatching { prefs.getCurrent().offlineOnlyMode }.getOrDefault(false)
        val onlineOk = !isOfflineMode && connectivity?.checkOnlineNow() != false
        val ai = smsAiParser
        if (parsed == null && allowGeminiFallback && ai != null && onlineOk) {
            val aiResult = runCatching {
                ai.parseUnmatchedSms(
                    sender = work.sender,
                    body = work.body,
                    receivedAtMillis = receivedAtMillis,
                    categories = work.categories
                )
            }.getOrNull()
            if (aiResult != null) {
                parsed = aiResult.parsed.copy(parseSource = SmsParseSource.GEMINI)
                geminiCatSuggestion = aiResult.suggestedCategoryName
                geminiCatIsGuess = aiResult.isCategoryGuess
                geminiIsLikelyPerson = aiResult.isLikelyPerson
                geminiConfidenceOverride = aiResult.geminiConfidence
                learnedTemplateCandidate = RegexTemplateSynthesizer.synthesize(
                    sender = work.sender,
                    body = work.body,
                    receivedAtMillis = receivedAtMillis,
                    parsed = aiResult.parsed,
                    rawDateTimeSnippet = aiResult.rawDateTimeSnippet
                )
            }
        }

        var aiCategoryHint = geminiCatSuggestion
        var aiCategoryGuess = geminiCatIsGuess
        if (parsed != null && aiCategoryHint.isNullOrBlank() && allowGeminiFallback && ai != null && onlineOk) {
            val merchantKey = MerchantNormalizer.normalizeKey(parsed.merchantRaw)
            val hasKnownRule = work.rules.any {
                (it.kind == SmsEditRuleKind.MESSAGE && it.signature == work.bodySignature) ||
                    (merchantKey.isNotEmpty() && it.kind == SmsEditRuleKind.MERCHANT && it.signature == merchantKey)
            }
            val memoryHit = if (merchantKey.isNotEmpty()) merchantMemory.lookup(parsed.merchantRaw) else null
            if (!hasKnownRule && memoryHit == null && !parsed.merchantRaw.isNullOrBlank()) {
                val hintCheck = hasBuiltInCategoryHint(parsed.merchantRaw, parsed.direction)
                if (!hintCheck) {
                    val pair = runCatching {
                        ai.suggestCategoryForMerchant(parsed.merchantRaw, parsed.direction, work.categories)
                    }.getOrNull()
                    if (pair != null) {
                        aiCategoryHint = pair.first
                        aiCategoryGuess = pair.second
                    }
                }
            }
        }

        // Phase C (locked, fast Room write + dedup + Inbox insert)
        return processMutex.withLock {
            finalizeIntoInbox(
                work = work,
                initialParsed = parsed,
                learnedTemplateCandidate = learnedTemplateCandidate,
                geminiCatSuggestion = aiCategoryHint,
                geminiCatIsGuess = aiCategoryGuess,
                geminiIsLikelyPerson = geminiIsLikelyPerson,
                geminiConfidenceOverride = geminiConfidenceOverride,
                notifySummary = notifySummary
            )
        }
    }

    private sealed class LocalPrep {
        data class Done(val outcome: SmsProcessOutcome) : LocalPrep()
        data class Continue(
            val smsId: Long,
            val sender: String,
            val body: String,
            val receivedAtMillis: Long,
            val simSlot: Int,
            val channel: String,
            val bodySignature: String,
            val accounts: List<AccountEntity>,
            val categories: List<CategoryEntity>,
            val templates: List<com.example.data.local.ParseTemplateEntity>,
            val rules: List<SmsEditRule>,
            val localParsed: ParsedSmsData?
        ) : LocalPrep()
    }

    private suspend fun prepareLocal(
        sender: String,
        body: String,
        receivedAtMillis: Long,
        requireAutoCaptureEnabled: Boolean,
        simSlot: Int,
        source: String,
        channel: String,
        bypassFilter: Boolean
    ): LocalPrep {
        val currentPrefs = prefs.getCurrent()
        DateUtils.setTimeZoneId(currentPrefs.timeZoneMode.zoneId)

        if (requireAutoCaptureEnabled && !currentPrefs.smsAutoCaptureEnabled) {
            return LocalPrep.Done(SmsProcessOutcome.Skipped("Auto capture disabled"))
        }

        val cleanSender = sender.trim()
        val cleanBody = body.trim()
        if (cleanSender.isEmpty() || cleanBody.isEmpty()) {
            return LocalPrep.Done(SmsProcessOutcome.Skipped("Blank SMS"))
        }

        ensureStarterTemplatesSeeded()

        val contentHash = SmsInboxMetaCodec.computeContentHash(cleanSender, cleanBody, receivedAtMillis)
        val existingRaw = db.smsRawDao().findByContentHash(contentHash)
            ?: db.smsRawDao().findDuplicateRaw(
                sender = cleanSender,
                body = cleanBody,
                receivedAt = receivedAtMillis
            )
        if (!bypassFilter && existingRaw != null &&
            existingRaw.processedStatus != SmsProcessStatus.PENDING &&
            existingRaw.processedStatus != SmsProcessStatus.FAILED
        ) {
            return LocalPrep.Done(SmsProcessOutcome.Skipped("Already processed (${existingRaw.processedStatus})"))
        }

        val smsId = existingRaw?.id ?: db.smsRawDao().insert(
            SmsRawEntity(
                sender = cleanSender,
                body = cleanBody,
                receivedAt = receivedAtMillis,
                processedStatus = SmsProcessStatus.PENDING,
                contentHash = contentHash,
                simSlot = simSlot,
                source = source
            )
        )

        val trackedRules = SmsTrackedSenderCodec.decode(currentPrefs.smsTrackedSendersJson)
        if (!bypassFilter) {
            val filterDecision = SmsMessageFilter.evaluate(cleanSender, cleanBody, trackedRules, receivedAtMillis)
            if (filterDecision is SmsFilterDecision.Ignore) {
                db.smsRawDao().updateStatusWithReason(smsId, SmsProcessStatus.IGNORED, filterDecision.reason)
                if (++ignoredInsertCounter % 25 == 0) {
                    db.smsRawDao().trimIgnored(120)
                }
                return LocalPrep.Done(SmsProcessOutcome.Ignored(smsId, filterDecision.reason))
            }
            registerTrackedSenderIfMissing(trackedRules, filterDecision as SmsFilterDecision.Keep)
        }

        val accounts = db.accountDao().getAll().filter { !it.archived }
        val categories = db.categoryDao().getAll()
        val templates = db.parseTemplateDao().getEnabled()
        val rules = smsEditLearner.loadRules()
        val bodySig = SmsEditRuleCodec.buildMessageSignature(cleanSender, cleanBody)

        // Check credit card bill-due reminder SMS before transaction parsing
        val ccDue = SmsMessageFilter.detectCreditCardBillDue(cleanSender, cleanBody, receivedAtMillis)
        val hasStrongVerb = Regex(
            "\\b(?:debited|credited|spent|paid|sent|received|withdrawn|charged|purchased)\\b",
            RegexOption.IGNORE_CASE
        ).containsMatchIn(cleanBody)
        if (ccDue != null && !hasStrongVerb) {
            val inboxId = createCcBillDueInboxItem(
                smsId = smsId,
                sender = cleanSender,
                body = cleanBody,
                ccDue = ccDue,
                accounts = accounts,
                receivedAtMillis = receivedAtMillis,
                simSlot = simSlot,
                bodySignature = bodySig,
                channel = channel
            )
            db.smsRawDao().updateStatusWithReason(smsId, SmsProcessStatus.NEEDS_REVIEW, "CC bill reminder")
            refreshDailySummaryNotification()
            return LocalPrep.Done(
                SmsProcessOutcome.NeedsReview(
                    smsId = smsId,
                    inboxId = inboxId,
                    confidence = 90,
                    reason = "Credit card bill reminder queued"
                )
            )
        }

        val localParsed = SmsRegexEngine.parseWithTemplates(
            sender = cleanSender,
            body = cleanBody,
            receivedAtMillis = receivedAtMillis,
            templates = templates
        )

        return LocalPrep.Continue(
            smsId = smsId,
            sender = cleanSender,
            body = cleanBody,
            receivedAtMillis = receivedAtMillis,
            simSlot = simSlot,
            channel = channel,
            bodySignature = bodySig,
            accounts = accounts,
            categories = categories,
            templates = templates,
            rules = rules,
            localParsed = localParsed
        )
    }

    private suspend fun finalizeIntoInbox(
        work: LocalPrep.Continue,
        initialParsed: ParsedSmsData?,
        learnedTemplateCandidate: com.example.data.local.ParseTemplateEntity?,
        geminiCatSuggestion: String?,
        geminiCatIsGuess: Boolean,
        geminiIsLikelyPerson: Boolean,
        geminiConfidenceOverride: Int?,
        notifySummary: Boolean
    ): SmsProcessOutcome {
        if (learnedTemplateCandidate != null && work.templates.none { it.regex == learnedTemplateCandidate.regex }) {
            db.parseTemplateDao().insert(learnedTemplateCandidate)
        }

        var parsed = initialParsed
        val preMsgRule = smsEditLearner.findMatchingRule(
            sender = work.sender,
            body = work.body,
            merchantRaw = parsed?.merchantRaw,
            preloadedRules = work.rules
        )
        if (parsed == null && preMsgRule != null && preMsgRule.kind == SmsEditRuleKind.MESSAGE) {
            parsed = SmsEditRuleCodec.synthesizeMinimalParsedFromRule(
                sender = work.sender,
                body = work.body,
                receivedAtMillis = work.receivedAtMillis,
                rule = preMsgRule
            )?.copy(parseSource = SmsParseSource.RULE)
        }

        if (parsed == null) {
            val inboxId = createUnparsedSmsInboxItem(
                smsId = work.smsId,
                sender = work.sender,
                body = work.body,
                receivedAtMillis = work.receivedAtMillis,
                simSlot = work.simSlot,
                bodySignature = work.bodySignature,
                channel = work.channel
            )
            db.smsRawDao().updateStatusWithReason(work.smsId, SmsProcessStatus.NEEDS_REVIEW, "No template match")
            if (notifySummary) refreshDailySummaryNotification()
            return SmsProcessOutcome.NeedsReview(
                smsId = work.smsId,
                inboxId = inboxId,
                confidence = 0,
                reason = "Needs review (no template match)"
            )
        }

        // Track regex template hit count
        parsed.templateId?.let { tid ->
            db.parseTemplateDao().incrementHit(tid, System.currentTimeMillis())
        }

        val accountMapping = SmsSmartRulesEngine.mapAccount(work.accounts, parsed)
        var matchedAccount = accountMapping.account
        val merchantKey = MerchantNormalizer.normalizeKey(parsed.merchantRaw)
        var displayMerchant = MerchantNormalizer.toDisplayName(parsed.merchantRaw) ?: parsed.merchantRaw

        // Smart Rule 1: Deduplication against saved transactions (UPI Ref + ±5m window + cross-channel)
        val refDup = parsed.upiRef?.takeIf { it.isNotBlank() }?.let { db.transactionDao().getByUpiRef(it) }
        val windowCandidates = db.transactionDao().findInAmountAndTimeWindow(
            amountPaise = parsed.amountPaise,
            minMillis = parsed.timestampMillis - 300_000L,
            maxMillis = parsed.timestampMillis + 300_000L
        )
        val dupCandidates = listOfNotNull(refDup) + windowCandidates
        val duplicateTx = SmsSmartRulesEngine.findDuplicateTransaction(
            existingTransactions = dupCandidates.distinctBy { it.id },
            parsed = parsed,
            resolvedAccountId = matchedAccount?.id
        )
        if (duplicateTx != null) {
            val merged = SmsSmartRulesEngine.mergeDuplicateInfo(duplicateTx, parsed, displayMerchant)
            if (merged != null) {
                db.transactionDao().update(merged)
            }
            db.smsRawDao().updateStatusWithReason(
                work.smsId,
                SmsProcessStatus.MERGED_DUPLICATE,
                "Merged with tx #${duplicateTx.id}"
            )
            return SmsProcessOutcome.Ignored(work.smsId, "Merged duplicate transaction #${duplicateTx.id}")
        }

        // Avoid queuing duplicate pending SMS / Notification Inbox drafts for the same payment
        val pendingSmsItems = db.inboxDao().getPendingSmsItems()
        val pendingMetas = mutableListOf<Triple<Long, Long, SmsInboxMeta>>()
        val pendingAmts = HashMap<Long, Long>()
        for (item in pendingSmsItems) {
            val meta = SmsInboxMetaCodec.extractFromCommandJson(item.parsedJson) ?: continue
            pendingMetas.add(Triple(item.id, item.createdAt, meta))
            item.parsedJson?.let { CommandJsonCodec.decodeStrict(it) }?.firstOrNull()?.amountPaise?.let {
                pendingAmts[item.id] = it
            }
        }
        val dupInboxId = SmsSmartRulesEngine.isDuplicatePendingInbox(pendingMetas, parsed, pendingAmts)
        if (dupInboxId != null) {
            db.smsRawDao().updateStatusWithReason(
                work.smsId,
                SmsProcessStatus.MERGED_DUPLICATE,
                "Duplicate of pending Inbox #$dupInboxId"
            )
            return SmsProcessOutcome.Ignored(work.smsId, "Merged duplicate alert (already in Inbox)")
        }

        // Smart Rule 2: Refund / Reversal detection (keeps exact originalTxId for 1-tap Net Off!)
        var refundOriginalTxId: Long? = null
        var refundHintNote: String? = null
        if (parsed.isRefundOrReversal && parsed.direction == SmsDirection.CREDIT) {
            val recentExpenses = db.transactionDao().findRecentExpensesForRefundMatch(parsed.dateEpochDay - 30L)
            val refundMatch = SmsSmartRulesEngine.matchRefundToOriginalDebit(
                recentExpenses = recentExpenses,
                refundSms = parsed,
                resolvedAccountId = matchedAccount?.id
            )
            if (refundMatch != null) {
                refundOriginalTxId = refundMatch.originalTx.id
                val origLabel = refundMatch.originalTx.payee?.takeIf { it.isNotBlank() } ?: "expense"
                val kindLabel = if (refundMatch.isFullRefund) "Full refund" else "Partial refund"
                refundHintNote = "$kindLabel for ${MoneyUtils.formatInr(refundMatch.originalTx.amountPaise)} ($origLabel)"
            }
        }

        // Check learned edit rules & merchant memory (using preloaded rules!)
        val learnedRule = smsEditLearner.findMatchingRule(
            sender = work.sender,
            body = work.body,
            merchantRaw = parsed.merchantRaw,
            preloadedRules = work.rules
        )
        val memoryHit: MerchantMemoryEntity? = if (merchantKey.isNotEmpty()) merchantMemory.lookup(parsed.merchantRaw) else null
        val merchantKnown = learnedRule != null || memoryHit != null

        if (learnedRule != null && !learnedRule.preferredPayee.isNullOrBlank()) {
            displayMerchant = learnedRule.preferredPayee
        } else if (memoryHit != null && memoryHit.displayName.isNotBlank()) {
            displayMerchant = memoryHit.displayName
        }

        // Smart Rule 3: ATM withdrawal, Credit Card bill payment, or internal self-transfer
        val specialTransfer = SmsSmartRulesEngine.resolveSpecialTransfer(
            accounts = work.accounts,
            parsed = parsed,
            primaryAccount = matchedAccount,
            body = work.body
        )

        val resolvedCmdType = when {
            learnedRule != null -> learnedRule.targetCommandType
            specialTransfer != null || memoryHit?.type == MerchantMemoryType.TRANSFER -> CommandType.TRANSFER
            memoryHit?.type == MerchantMemoryType.LEDGER_BORROW -> CommandType.BORROW
            memoryHit?.type == MerchantMemoryType.LEDGER_LEND -> CommandType.LEND
            memoryHit?.type == MerchantMemoryType.INCOME -> CommandType.INCOME
            memoryHit?.type == MerchantMemoryType.EXPENSE -> CommandType.EXPENSE
            parsed.direction == SmsDirection.CREDIT -> CommandType.INCOME
            else -> CommandType.EXPENSE
        }

        val isTransferLike = resolvedCmdType == CommandType.TRANSFER
        val isLedgerType = resolvedCmdType in setOf(
            CommandType.LEND,
            CommandType.BORROW,
            CommandType.REPAYMENT_RECEIVED,
            CommandType.REPAYMENT_PAID
        )

        // Apply user-learned account preference (sender+last4, exact body signature, or merchant fallback)
        var unknownAccountFlag = accountMapping.isUnknownLast4
        var accountLearnedApplied = false
        val learnedAccountRule = smsEditLearner.findLearnedAccountRule(
            sender = work.sender,
            body = work.body,
            last4 = parsed.accountLast4,
            merchantRaw = parsed.merchantRaw,
            preloadedRules = work.rules
        )
        if (learnedAccountRule?.preferredAccountId != null) {
            val learnedAcc = work.accounts.firstOrNull { it.id == learnedAccountRule.preferredAccountId }
            if (learnedAcc != null) {
                val isExactAccountRule = learnedAccountRule.kind == SmsEditRuleKind.ACCOUNT
                val compatibleLast4 = isExactAccountRule ||
                    parsed.accountLast4 == null ||
                    SmsEditRuleCodec.normalizeLast4(learnedAccountRule.sourceAccountLast4) ==
                        SmsEditRuleCodec.normalizeLast4(parsed.accountLast4) ||
                    learnedAccountRule.signature == work.bodySignature ||
                    (!accountMapping.isUnknownLast4 &&
                        !accountMapping.explicitlyMappedByLast4OrBank &&
                        learnedAccountRule.sourceAccountLast4 == null)
                if (compatibleLast4) {
                    matchedAccount = learnedAcc
                    unknownAccountFlag = false
                    accountLearnedApplied = true
                }
            }
        }
        if (!accountLearnedApplied && learnedRule?.preferredAccountId != null) {
            val learnedAcc = work.accounts.firstOrNull { it.id == learnedRule.preferredAccountId }
            val parsedL4 = SmsEditRuleCodec.normalizeLast4(parsed.accountLast4)
            val ruleL4 = SmsEditRuleCodec.normalizeLast4(learnedRule.sourceAccountLast4)
            val sameLast4 = parsedL4 == null ||
                (ruleL4 != null && ruleL4 == parsedL4) ||
                (!unknownAccountFlag && !accountMapping.explicitlyMappedByLast4OrBank && ruleL4 == null)
            if (learnedAcc != null && sameLast4) {
                matchedAccount = learnedAcc
                unknownAccountFlag = false
                accountLearnedApplied = true
            }
        }

        val learnedToAccount = learnedRule?.preferredToAccountId?.let { tid ->
            work.accounts.firstOrNull { it.id == tid }
        }

        val desiredCatKind = if (resolvedCmdType == CommandType.INCOME) CategoryKind.INCOME else CategoryKind.EXPENSE
        val learnedCategory = if (!isTransferLike && !isLedgerType && !learnedRule?.preferredCategoryName.isNullOrBlank()) {
            work.categories.firstOrNull {
                it.kind == desiredCatKind && it.name.equals(learnedRule!!.preferredCategoryName, ignoreCase = true)
            }
        } else null

        val (matchedCategory, categoryKnown, isCategoryGuess) = if (learnedCategory != null) {
            ResolvedCategoryResult(learnedCategory, categoryKnown = true, isGuess = false)
        } else if (isTransferLike || isLedgerType) {
            ResolvedCategoryResult(null, categoryKnown = true, isGuess = false)
        } else {
            resolveCategoryLocalAndHint(
                categories = work.categories,
                parsed = parsed,
                memoryHit = memoryHit,
                geminiCatSuggestion = geminiCatSuggestion,
                geminiCatIsGuess = geminiCatIsGuess,
                desiredKindOverride = desiredCatKind
            )
        }

        // Balance reconciliation discrepancy & anomaly alerts (P3-3 & P3-10)
        val recentTxs = db.transactionDao().getRecent(60)
        val anomalyAlert = SmsSmartRulesEngine.detectSpendAnomaly(parsed, recentTxs, merchantKey)
        val balanceDiffPaise = if (matchedAccount != null && parsed.availableBalancePaise != null &&
            matchedAccount.type != AccountType.CREDIT_CARD
        ) {
            val currentBal = computeAccountBalancePaise(matchedAccount)
            SmsSmartRulesEngine.checkBalanceDiscrepancy(
                bankAvailableBalancePaise = parsed.availableBalancePaise,
                currentXTrackBalancePaise = currentBal,
                incomingAmountPaise = parsed.amountPaise,
                direction = parsed.direction,
                accountType = matchedAccount.type
            )
        } else null

        val heuristicPerson = MerchantNormalizer.isLikelyPersonName(parsed.merchantRaw, parsed.mode, work.body)
        val isP2pUnlearned = !isTransferLike &&
            !isLedgerType &&
            learnedRule == null &&
            memoryHit == null &&
            (heuristicPerson || geminiIsLikelyPerson) &&
            !displayMerchant.isNullOrBlank()

        val hasMerchant = !displayMerchant.isNullOrBlank()
        val hasAnyLearnedRule = learnedRule != null || accountLearnedApplied
        val breakdown = SmsRegexEngine.computeConfidence(
            templateQualityScore = parsed.templateQualityScore,
            merchantKnown = merchantKnown || isTransferLike,
            hasMerchantText = hasMerchant,
            accountMapped = accountMapping.explicitlyMappedByLast4OrBank || (accountLearnedApplied && matchedAccount != null),
            hasAccountLast4 = !parsed.accountLast4.isNullOrBlank(),
            categoryKnown = categoryKnown || isTransferLike || isLedgerType,
            isCategoryGuess = isCategoryGuess && !isTransferLike && !isLedgerType
        )
        var confidence = breakdown.total
        if (geminiConfidenceOverride != null) {
            confidence = ((confidence + geminiConfidenceOverride) / 2).coerceIn(0, 100)
        }
        if (hasAnyLearnedRule) confidence = confidence.coerceAtLeast(88)
        if (isCategoryGuess && categoryKnown && !isTransferLike && !isLedgerType) {
            confidence = (confidence - 8).coerceAtLeast(35)
        }
        if (isP2pUnlearned || unknownAccountFlag) {
            confidence = confidence.coerceAtMost(74)
        }

        val transferFrom = if (isTransferLike) (matchedAccount ?: specialTransfer?.fromAccount) else matchedAccount
        val transferTo = if (isTransferLike) (learnedToAccount ?: specialTransfer?.toAccount) else null
        val personForInbox = if (isLedgerType) learnedRule?.preferredPersonName ?: displayMerchant else null
        val noteForInbox = learnedRule?.preferredNote ?: specialTransfer?.note ?: refundHintNote

        val effectiveParseSource = when {
            work.channel == "NOTIFICATION" && parsed.parseSource == SmsParseSource.REGEX -> SmsParseSource.NOTIFICATION
            learnedRule != null && parsed.parseSource == SmsParseSource.REGEX -> SmsParseSource.RULE
            else -> parsed.parseSource
        }

        // Inbox-first policy: EVERY SMS draft goes to Inbox for user verification & approval.
        val inboxId = createReadySmsInboxItem(
            smsId = work.smsId,
            sender = work.sender,
            body = work.body,
            parsed = parsed,
            displayMerchant = displayMerchant,
            merchantKey = merchantKey,
            matchedAccount = transferFrom,
            toAccount = transferTo,
            matchedCategory = if (isTransferLike || isLedgerType) null else matchedCategory,
            cmdTypeOverride = resolvedCmdType,
            personName = personForInbox,
            noteOverride = noteForInbox,
            isP2pCandidate = isP2pUnlearned,
            isUnknownAccount = unknownAccountFlag,
            suggestedAccountLabel = accountMapping.suggestedAccountLabel,
            appliedLearnedRule = hasAnyLearnedRule,
            confidence = confidence,
            receivedAtMillis = work.receivedAtMillis,
            parseSource = effectiveParseSource,
            refundOriginalTxId = refundOriginalTxId,
            refundHint = refundHintNote,
            balanceReconcileDiffPaise = balanceDiffPaise,
            anomalyAlert = anomalyAlert,
            simSlot = work.simSlot,
            bodySignature = work.bodySignature,
            channel = work.channel
        )
        db.smsRawDao().updateStatusWithReason(work.smsId, SmsProcessStatus.NEEDS_REVIEW, null)
        if (notifySummary) refreshDailySummaryNotification()
        return SmsProcessOutcome.NeedsReview(
            smsId = work.smsId,
            inboxId = inboxId,
            confidence = confidence,
            reason = when {
                unknownAccountFlag -> "Unknown account ••${parsed.accountLast4}"
                isP2pUnlearned -> "Confirm Expense or Ledger for $displayMerchant"
                refundOriginalTxId != null -> refundHintNote ?: "Refund match ready"
                hasAnyLearnedRule -> "Ready for approval (learned rule applied)"
                else -> "Ready in Inbox for approval"
            }
        )
    }

    private suspend fun computeAccountBalancePaise(account: AccountEntity): Long {
        val allTx = db.transactionDao().getAll()
        val allLedger = db.ledgerEntryDao().getAll()
        var bal = account.openingBalancePaise
        for (tx in allTx) {
            when (tx.type) {
                TransactionType.INCOME -> if (tx.accountId == account.id) bal += tx.amountPaise
                TransactionType.EXPENSE -> if (tx.accountId == account.id) bal -= tx.amountPaise
                TransactionType.TRANSFER -> {
                    if (tx.accountId == account.id) bal -= tx.amountPaise
                    if (tx.toAccountId == account.id) bal += tx.amountPaise
                }
            }
        }
        for (le in allLedger) {
            if (le.accountId == account.id) {
                when (le.kind) {
                    LedgerKind.BORROW, LedgerKind.REPAY_RECEIVED -> bal += le.amountPaise
                    LedgerKind.LEND, LedgerKind.REPAY_PAID -> bal -= le.amountPaise
                }
            }
        }
        return bal
    }

    /**
     * Records a user correction against the regex template that parsed the SMS.
     * Auto-quarantines noisy templates (missCount >= 3 && missCount > hitCount).
     */
    suspend fun recordTemplateCorrection(templateId: Long?) {
        if (templateId == null) return
        db.parseTemplateDao().incrementMiss(templateId)
        val tpl = db.parseTemplateDao().getAll().firstOrNull { it.id == templateId } ?: return
        if (tpl.missCount >= 3 && tpl.missCount > tpl.hitCount && tpl.isEnabled) {
            db.parseTemplateDao().setEnabled(tpl.id, false)
        }
    }

    suspend fun setTemplateEnabled(templateId: Long, enabled: Boolean) {
        db.parseTemplateDao().setEnabled(templateId, enabled)
    }

    suspend fun deleteTemplate(templateId: Long) {
        db.parseTemplateDao().deleteById(templateId)
    }

    /** Live dry-run preview for the Settings > Auto Capture "Test / Paste SMS" sandbox. */
    suspend fun parsePreviewForTester(sender: String, body: String): TesterPreviewResult {
        ensureStarterTemplatesSeeded()
        val cleanSender = sender.trim()
        val cleanBody = body.trim()
        val currentPrefs = prefs.getCurrent()
        val trackedRules = SmsTrackedSenderCodec.decode(currentPrefs.smsTrackedSendersJson)
        val decision = SmsMessageFilter.evaluate(cleanSender, cleanBody, trackedRules)
        val redacted = SmsPiiScrubber.redactForPreview(cleanBody)
        val bodySig = SmsEditRuleCodec.buildMessageSignature(cleanSender, cleanBody)
        if (decision is SmsFilterDecision.Ignore) {
            return TesterPreviewResult(
                filterPassed = false,
                filterReason = decision.reason,
                redactedForAi = redacted,
                parsed = null,
                parseSource = "-",
                matchedAccountName = null,
                isUnknownAccount = false,
                matchedCategoryName = null,
                commandType = "-",
                appliedRuleLabel = null,
                bodySignature = bodySig
            )
        }
        val ccDue = SmsMessageFilter.detectCreditCardBillDue(cleanSender, cleanBody, System.currentTimeMillis())
        val templates = db.parseTemplateDao().getEnabled()
        val rules = smsEditLearner.loadRules()
        var parsed = SmsRegexEngine.parseWithTemplates(cleanSender, cleanBody, System.currentTimeMillis(), templates)
        var source = if (parsed != null) SmsParseSource.REGEX else "UNPARSED"
        val preRule = smsEditLearner.findMatchingRule(cleanSender, cleanBody, parsed?.merchantRaw, rules)
        if (parsed == null && preRule != null && preRule.kind == SmsEditRuleKind.MESSAGE) {
            parsed = SmsEditRuleCodec.synthesizeMinimalParsedFromRule(cleanSender, cleanBody, System.currentTimeMillis(), preRule)
            if (parsed != null) source = SmsParseSource.RULE
        }
        val accounts = db.accountDao().getAll().filter { !it.archived }
        val categories = db.categoryDao().getAll()
        val accMap = parsed?.let { SmsSmartRulesEngine.mapAccount(accounts, it) }
        val learnedAccRule = smsEditLearner.findLearnedAccountRule(
            cleanSender, cleanBody, parsed?.accountLast4, parsed?.merchantRaw, rules
        )
        val resolvedAccName = learnedAccRule?.preferredAccountName
            ?: accMap?.account?.name
            ?: accMap?.suggestedAccountLabel
        val isUnknown = learnedAccRule == null && (accMap?.isUnknownLast4 == true)
        val memHit = parsed?.merchantRaw?.let { merchantMemory.lookup(it) }
        val cmdType = when {
            ccDue != null && parsed == null -> CommandType.REMINDER
            preRule != null -> preRule.targetCommandType
            memHit?.type == MerchantMemoryType.TRANSFER -> CommandType.TRANSFER
            memHit?.type == MerchantMemoryType.LEDGER_BORROW -> CommandType.BORROW
            memHit?.type == MerchantMemoryType.LEDGER_LEND -> CommandType.LEND
            parsed?.direction == SmsDirection.CREDIT -> CommandType.INCOME
            parsed != null -> CommandType.EXPENSE
            else -> "-"
        }
        val catName = preRule?.preferredCategoryName
            ?: memHit?.category?.takeIf { it.isNotBlank() }
            ?: parsed?.let {
                resolveCategoryLocalAndHint(categories, it, memHit, null, true).category?.name
            }
        val ruleLabel = learnedAccRule?.let { "Account rule (${it.preferredAccountName})" }
            ?: preRule?.let { "Edit rule (${it.kind})" }
        return TesterPreviewResult(
            filterPassed = true,
            filterReason = "Passed bank/UPI filter",
            redactedForAi = redacted,
            parsed = parsed,
            parseSource = source,
            matchedAccountName = resolvedAccName,
            isUnknownAccount = isUnknown,
            matchedCategoryName = catName,
            commandType = cmdType,
            appliedRuleLabel = ruleLabel,
            bodySignature = bodySig,
            ccBillDue = ccDue
        )
    }

    /**
     * Rescues a falsely ignored SMS log entry by bypassing the filter and queueing it in Inbox.
     */
    suspend fun rescueDroppedSms(smsId: Long): SmsProcessOutcome {
        val raw = db.smsRawDao().getById(smsId) ?: return SmsProcessOutcome.Skipped("SMS log not found")
        db.smsRawDao().updateStatusWithReason(smsId, SmsProcessStatus.PENDING, null)
        return processIncomingSms(
            sender = raw.sender,
            body = raw.body,
            receivedAtMillis = raw.receivedAt,
            requireAutoCaptureEnabled = false,
            notifySummary = true,
            allowGeminiFallback = true,
            simSlot = raw.simSlot,
            source = "RESCUED",
            channel = if (raw.source == "NOTIFICATION") "NOTIFICATION" else "SMS",
            bypassFilter = true
        )
    }

    /** Retries FAILED/PENDING raw SMS items left behind by transient errors or process kills. */
    suspend fun retryRetryableSms(): Int {
        val retryable = db.smsRawDao().getRetryable(30)
        var retried = 0
        for (raw in retryable) {
            val outcome = runCatching {
                processIncomingSms(
                    sender = raw.sender,
                    body = raw.body,
                    receivedAtMillis = raw.receivedAt,
                    requireAutoCaptureEnabled = true,
                    notifySummary = false,
                    allowGeminiFallback = true,
                    simSlot = raw.simSlot,
                    source = raw.source,
                    channel = if (raw.source == "NOTIFICATION") "NOTIFICATION" else "SMS"
                )
            }.onFailure { err ->
                db.smsRawDao().markFailed(raw.id, err.message?.take(120))
            }.getOrNull()
            if (outcome != null && outcome !is SmsProcessOutcome.Skipped) {
                retried++
            }
        }
        if (retried > 0) refreshDailySummaryNotification()
        return retried
    }

    /**
     * 1-tap refund net-off: reduces or deletes the original expense matched by [refundInboxId]
     * and marks both the Inbox item and raw SMS as REFUND_NETTED.
     */
    suspend fun netRefundInboxItem(inboxId: Long, originalTxId: Long): Boolean {
        val item = db.inboxDao().getById(inboxId) ?: return false
        val origTx = db.transactionDao().getById(originalTxId) ?: return false
        val cmds = item.parsedJson?.let { CommandJsonCodec.decodeStrict(it) }.orEmpty()
        val refundPaise = cmds.firstOrNull()?.amountPaise ?: return false
        if (refundPaise <= 0L) return false

        db.withTransaction {
            if (refundPaise >= origTx.amountPaise) {
                db.transactionDao().deleteById(origTx.id)
            } else {
                val remaining = origTx.amountPaise - refundPaise
                val tag = "Refund netted (${MoneyUtils.formatInr(refundPaise)})"
                val newNote = listOfNotNull(origTx.note?.takeIf { it.isNotBlank() }, tag).joinToString(" · ")
                db.transactionDao().update(origTx.copy(amountPaise = remaining, note = newNote))
            }
            db.inboxDao().update(item.copy(status = InboxStatus.CONFIRMED, updatedAt = System.currentTimeMillis()))
            item.smsId?.let { sId ->
                db.smsRawDao().updateStatusWithReason(sId, SmsProcessStatus.REFUND_NETTED, "Netted tx #${origTx.id}")
            }
        }
        origTx.categoryId?.let { inboxPipeline.evaluateBudgets(setOf(it), setOf(origTx.dateEpochDay)) }
        refreshDailySummaryNotification()
        return true
    }

    /**
     * Approves multiple ready Inbox SMS drafts in one pass (skips unknown-account, unparsed, or P2P items).
     */
    suspend fun bulkApproveInbox(ids: Set<Long>): Int {
        var approved = 0
        for (id in ids) {
            val item = db.inboxDao().getById(id) ?: continue
            if (item.status != InboxStatus.READY_TO_REVIEW) continue
            val meta = SmsInboxMetaCodec.extractFromCommandJson(item.parsedJson)
            if (meta?.isUnknownAccount == true || meta?.isP2pCandidate == true) continue
            if (meta?.isCreditCardBillDue == true) continue
            val res = confirmSmsInboxQuick(id)
            if (res != null) approved++
        }
        refreshDailySummaryNotification()
        return approved
    }

    /**
     * Links an unknown 4-digit SMS account suffix (OR body pattern when last4 is absent!)
     * to an existing account or creates a new account, remembers BOTH (sender+last4) and
     * the normalized SMS body signature, updates matching pending drafts in Inbox,
     * and confirms [inboxItemId].
     */
    suspend fun linkOrCreateAccountAndConfirmInbox(
        inboxItemId: Long,
        existingAccountId: Long?,
        newAccountName: String?,
        newAccountType: String?,
        last4: String?
    ): LinkAccountResult {
        val triggerItem = db.inboxDao().getById(inboxItemId)
            ?: return LinkAccountResult(null, 0, null)
        val triggerMeta = SmsInboxMetaCodec.extractFromCommandJson(triggerItem.parsedJson)
        val triggerRawSms = triggerItem.smsId?.let { db.smsRawDao().getById(it) }
        val triggerSender = triggerRawSms?.sender ?: triggerMeta?.sender.orEmpty()
        val triggerLast4 = SmsEditRuleCodec.normalizeLast4(last4 ?: triggerMeta?.accountLast4)
        val triggerBody = triggerRawSms?.body ?: triggerItem.rawText
        val triggerBodySig = triggerMeta?.bodySignature
            ?: SmsEditRuleCodec.buildMessageSignature(triggerSender, triggerBody)

        val targetAcc = db.withTransaction {
            val chosenId = if (existingAccountId != null) {
                val acc = db.accountDao().getById(existingAccountId)
                if (acc != null && triggerLast4 != null && acc.last4.isNullOrBlank()) {
                    db.accountDao().update(acc.copy(last4 = triggerLast4))
                }
                acc?.id
            } else if (!newAccountName.isNullOrBlank()) {
                db.accountDao().insert(
                    AccountEntity(
                        name = newAccountName.trim(),
                        type = newAccountType ?: AccountType.BANK,
                        openingBalancePaise = 0L,
                        last4 = triggerLast4
                    )
                )
            } else null

            val resolvedAcc = chosenId?.let { db.accountDao().getById(it) }
            if (resolvedAcc != null && !triggerItem.parsedJson.isNullOrBlank()) {
                val cmds = CommandJsonCodec.decodeStrict(triggerItem.parsedJson).orEmpty()
                if (cmds.isNotEmpty()) {
                    val updatedCmds = cmds.mapIndexed { idx, cmd ->
                        if (idx == 0) {
                            cmd.copy(
                                accountId = resolvedAcc.id,
                                accountName = resolvedAcc.name,
                                understood = rewriteUnderstoodAccount(cmd.understood, resolvedAcc.name)
                            )
                        } else cmd
                    }
                    var json = CommandJsonCodec.encode(updatedCmds)
                    if (triggerMeta != null) {
                        json = SmsInboxMetaCodec.attachToCommandJson(
                            json,
                            triggerMeta.copy(
                                isUnknownAccount = false,
                                suggestedAccountLabel = null,
                                appliedLearnedRule = true,
                                bodySignature = triggerBodySig
                            )
                        )
                    }
                    db.inboxDao().update(
                        triggerItem.copy(
                            parsedJson = json,
                            confidence = maxOf(triggerItem.confidence ?: 85, 88),
                            updatedAt = System.currentTimeMillis()
                        )
                    )
                }
            }
            resolvedAcc
        } ?: return LinkAccountResult(null, 0, null)

        val triggerCmdType = CommandJsonCodec.decodeStrict(triggerItem.parsedJson.orEmpty())
            ?.firstOrNull()?.type ?: CommandType.EXPENSE
        smsEditLearner.rememberAccountMapping(
            sender = triggerSender,
            last4 = triggerLast4,
            body = triggerBody,
            accountId = targetAcc.id,
            accountName = targetAcc.name,
            cmdTypeHint = triggerCmdType
        )

        val updatedOther = applyLearnedAccountToPendingInbox(
            account = targetAcc,
            sender = triggerSender,
            last4 = triggerLast4,
            bodySignature = triggerBodySig,
            excludeInboxId = inboxItemId
        )

        val savedId = confirmSmsInboxQuick(inboxItemId)
        return LinkAccountResult(
            savedId = savedId,
            updatedPendingCount = updatedOther,
            accountName = targetAcc.name
        )
    }

    /**
     * Propagates a newly linked/created account choice across all pending SMS Inbox drafts
     * that share the same (sender + last4) OR the exact same normalized message body signature.
     */
    suspend fun applyLearnedAccountToPendingInbox(
        account: AccountEntity,
        sender: String,
        last4: String?,
        bodySignature: String? = null,
        excludeInboxId: Long? = null
    ): Int {
        val cleanLast4 = SmsEditRuleCodec.normalizeLast4(last4 ?: account.last4)
        val targetSenderCore = SmsMessageFilter.extractSenderCore(sender)
        if (cleanLast4 == null && targetSenderCore.isBlank() && bodySignature.isNullOrBlank()) return 0

        val pendingSms = db.inboxDao().getPendingSmsItems().filter { it.id != excludeInboxId }
        if (pendingSms.isEmpty()) return 0

        var updatedCount = 0
        db.withTransaction {
            for (item in pendingSms) {
                val rawParsedJson = item.parsedJson ?: continue
                val meta = SmsInboxMetaCodec.extractFromCommandJson(rawParsedJson) ?: continue
                val itemLast4 = SmsEditRuleCodec.normalizeLast4(meta.accountLast4)
                val itemSenderCore = SmsMessageFilter.extractSenderCore(meta.sender)
                val itemBodySig = meta.bodySignature ?: SmsEditRuleCodec.buildMessageSignature(meta.sender, item.rawText)

                val bodySigMatch = !bodySignature.isNullOrBlank() && itemBodySig == bodySignature &&
                    (cleanLast4 == null || itemLast4 == null || itemLast4 == cleanLast4)
                val last4SenderMatch = cleanLast4 != null &&
                    itemLast4 == cleanLast4 &&
                    targetSenderCore.isNotBlank() &&
                    itemSenderCore.equals(targetSenderCore, ignoreCase = true)
                val senderOnlyMatch = cleanLast4 == null &&
                    itemLast4 == null &&
                    targetSenderCore.isNotBlank() &&
                    itemSenderCore.equals(targetSenderCore, ignoreCase = true) &&
                    (meta.isUnknownAccount || CommandJsonCodec.decodeStrict(rawParsedJson)?.firstOrNull()?.accountId == null)

                if (!bodySigMatch && !last4SenderMatch && !senderOnlyMatch) continue

                val cmds = CommandJsonCodec.decodeStrict(rawParsedJson).orEmpty()
                if (cmds.isEmpty()) continue
                val first = cmds.first()
                if (first.accountId == account.id && !meta.isUnknownAccount) continue

                val updatedCmds = cmds.mapIndexed { idx, cmd ->
                    if (idx == 0) {
                        cmd.copy(
                            accountId = account.id,
                            accountName = account.name,
                            understood = rewriteUnderstoodAccount(cmd.understood, account.name)
                        )
                    } else cmd
                }
                val newConf = maxOf(meta.confidence, item.confidence ?: 0, 88)
                val newMeta = meta.copy(
                    isUnknownAccount = false,
                    suggestedAccountLabel = null,
                    appliedLearnedRule = true,
                    confidence = newConf,
                    bodySignature = itemBodySig
                )
                val updatedJson = SmsInboxMetaCodec.attachToCommandJson(
                    CommandJsonCodec.encode(updatedCmds),
                    newMeta
                )
                db.inboxDao().update(
                    item.copy(
                        parsedJson = updatedJson,
                        confidence = newConf,
                        updatedAt = System.currentTimeMillis()
                    )
                )
                updatedCount++
            }
        }
        return updatedCount
    }

    private fun rewriteUnderstoodAccount(understood: String, accountName: String): String {
        val openIdx = understood.lastIndexOf(" (")
        val closeIdx = understood.lastIndexOf(')')
        return if (openIdx >= 0 && closeIdx > openIdx) {
            understood.substring(0, openIdx) + " ($accountName)" + understood.substring(closeIdx + 1)
        } else {
            "$understood ($accountName)"
        }
    }

    suspend fun confirmSmsP2pChoice(
        inboxItemId: Long,
        choice: String,
        personNameOverride: String? = null
    ): Long? {
        val item = db.inboxDao().getById(inboxItemId) ?: return null
        val meta = SmsInboxMetaCodec.extractFromCommandJson(item.parsedJson)
        val cmds = item.parsedJson?.let { CommandJsonCodec.decodeStrict(it) }.orEmpty()
        val first = cmds.firstOrNull()
        val rawMerchant = personNameOverride ?: meta?.merchantDisplay ?: first?.payee

        return when (choice) {
            MerchantMemoryType.LEDGER_LEND, MerchantMemoryType.LEDGER_BORROW -> {
                val accounts = db.accountDao().getAll().filter { !it.archived }
                val ledgerId = merchantMemory.resolveP2pInboxAsLedger(
                    inboxId = inboxItemId,
                    kind = if (choice == MerchantMemoryType.LEDGER_BORROW) LedgerKind.BORROW else LedgerKind.LEND,
                    accounts = accounts
                )
                refreshDailySummaryNotification()
                ledgerId
            }
            else -> {
                val memType = if (choice == MerchantMemoryType.INCOME || first?.type == CommandType.INCOME) {
                    MerchantMemoryType.INCOME
                } else {
                    MerchantMemoryType.EXPENSE
                }
                val defaultCat = if (memType == MerchantMemoryType.INCOME) "Other Income" else "Other"
                merchantMemory.rememberP2pChoice(
                    rawMerchant = rawMerchant,
                    choiceType = memType,
                    fallbackCategoryName = first?.categoryName ?: defaultCat
                )
                confirmSmsInboxQuick(inboxItemId)
            }
        }
    }

    suspend fun confirmSmsInboxQuick(inboxItemId: Long): Long? {
        val item = db.inboxDao().getById(inboxItemId) ?: return null
        val cmds = item.parsedJson?.let { CommandJsonCodec.decodeStrict(it) }.orEmpty()
        val first = cmds.firstOrNull() ?: return null
        val amt = first.amountPaise ?: return null
        if (amt <= 0L) return null

        val accounts = db.accountDao().getAll().filter { !it.archived }
        val categories = db.categoryDao().getAll()

        val accId = first.accountId ?: accounts.firstOrNull {
            !first.accountName.isNullOrBlank() && it.name.equals(first.accountName, ignoreCase = true)
        }?.id ?: return null

        if (first.type == CommandType.LEND || first.type == CommandType.BORROW) {
            val ledgerId = merchantMemory.resolveP2pInboxAsLedger(
                inboxId = inboxItemId,
                kind = if (first.type == CommandType.BORROW) LedgerKind.BORROW else LedgerKind.LEND,
                accounts = accounts
            )
            refreshDailySummaryNotification()
            return ledgerId
        }

        val txType = when (first.type) {
            CommandType.INCOME -> TransactionType.INCOME
            CommandType.TRANSFER -> TransactionType.TRANSFER
            else -> TransactionType.EXPENSE
        }
        val catKind = if (txType == TransactionType.INCOME) CategoryKind.INCOME else CategoryKind.EXPENSE
        val matchedCat = if (txType == TransactionType.TRANSFER) {
            null
        } else {
            first.categoryId?.let { cid -> categories.firstOrNull { it.id == cid } }
                ?: categories.firstOrNull {
                    it.kind == catKind && !first.categoryName.isNullOrBlank() &&
                        it.name.equals(first.categoryName, ignoreCase = true)
                }
                ?: categories.firstOrNull { it.kind == catKind && it.name.contains("Other", true) }
                ?: categories.firstOrNull { it.kind == catKind }
        }

        val toAccId = if (txType == TransactionType.TRANSFER) {
            first.toAccountId ?: accounts.firstOrNull { it.id != accId }?.id
        } else null
        if (txType == TransactionType.TRANSFER && (toAccId == null || toAccId == accId)) return null

        val meta = SmsInboxMetaCodec.extractFromCommandJson(item.parsedJson)
        val savedSource = if (meta?.channel == "NOTIFICATION") {
            TransactionSource.NOTIFICATION
        } else if (item.smsId != null) {
            TransactionSource.SMS
        } else {
            TransactionSource.MANUAL
        }

        val txDateEpoch = first.dateEpochDay ?: DateUtils.todayEpochDay()
        val savedTxId = db.withTransaction {
            val tx = TransactionEntity(
                type = txType,
                amountPaise = amt,
                accountId = accId,
                toAccountId = toAccId,
                categoryId = matchedCat?.id,
                payee = first.payee,
                note = first.note,
                dateEpochDay = txDateEpoch,
                sourceInboxId = item.id,
                source = savedSource,
                smsId = item.smsId,
                upiRef = meta?.upiRef,
                confidence = item.confidence ?: meta?.confidence ?: 100,
                autoSaved = false
            )
            val txId = db.transactionDao().insert(tx)
            db.inboxDao().update(
                item.copy(
                    status = InboxStatus.CONFIRMED,
                    updatedAt = System.currentTimeMillis()
                )
            )
            item.smsId?.let { sId ->
                db.smsRawDao().updateStatusWithReason(sId, SmsProcessStatus.CONFIRMED, null)
            }
            txId
        }
        if (!first.payee.isNullOrBlank() && matchedCat != null && txType != TransactionType.TRANSFER) {
            merchantMemory.rememberCategory(first.payee, matchedCat.name, txType)
        }
        if (txType == TransactionType.EXPENSE && matchedCat != null) {
            inboxPipeline.evaluateBudgets(setOf(matchedCat.id), setOf(txDateEpoch))
        }
        refreshDailySummaryNotification()
        return savedTxId
    }

    suspend fun undoAutoSavedTransaction(txId: Long): Boolean {
        val existing = db.transactionDao().getById(txId) ?: return false
        db.withTransaction {
            db.transactionDao().deleteById(txId)
            existing.smsId?.let { smsId ->
                db.smsRawDao().updateStatusWithReason(smsId, SmsProcessStatus.UNDONE, "Undone by user")
            }
        }
        refreshDailySummaryNotification()
        return true
    }

    suspend fun wipeAllRawSms(): Int {
        return db.withTransaction {
            val count = db.smsRawDao().getAll().size
            db.inboxDao().clearAllSmsLinks()
            db.smsRawDao().deleteAll()
            count
        }.also {
            refreshDailySummaryNotification()
        }
    }

    suspend fun refreshDailySummaryNotification() {
        val userPrefs = prefs.getCurrent()
        if (!userPrefs.smsAutoCaptureEnabled) return
        val todayStart = DateUtils.epochDayToStartMillis(DateUtils.todayEpochDay())
        val todayEnd = todayStart + 86_400_000L - 1L

        val todaySms = db.smsRawDao().getBetween(todayStart, todayEnd)
        val todayNewDrafts = todaySms.count { it.processedStatus == SmsProcessStatus.NEEDS_REVIEW }
        val pendingInboxSms = db.inboxDao().getPendingSmsItems()
        val needsReviewCount = pendingInboxSms.size
        if (todayNewDrafts == 0 && needsReviewCount == 0) {
            notifications.cancelSmsDailySummaryNotification()
            return
        }
        val latestDesc = pendingInboxSms.firstOrNull()?.let { item ->
            val firstCmd = item.parsedJson?.let { CommandJsonCodec.decodeStrict(it) }?.firstOrNull()
            firstCmd?.understood?.takeIf { it.isNotBlank() }
                ?: item.rawText.trim().replace('\n', ' ').take(60)
        }
        notifications.showSmsDailySummaryNotification(
            autoSavedCount = todayNewDrafts,
            needsReviewCount = needsReviewCount,
            latestAutoTxId = null,
            latestDesc = latestDesc
        )
    }

    private suspend fun registerTrackedSenderIfMissing(
        currentRules: List<TrackedSenderRule>,
        keep: SmsFilterDecision.Keep
    ) {
        val exists = currentRules.any { r ->
            r.pattern.equals(keep.senderCore, ignoreCase = true) ||
                r.pattern.equals(keep.normalizedSender, ignoreCase = true)
        }
        if (!exists && keep.senderCore.isNotBlank()) {
            val label = keep.matchedRuleLabel ?: SmsMessageFilter.inferBankDisplayName(keep.normalizedSender) ?: keep.senderCore
            val updated = currentRules + TrackedSenderRule(
                pattern = keep.senderCore,
                displayName = label,
                enabled = true
            )
            prefs.setSmsTrackedSendersJson(SmsTrackedSenderCodec.encode(updated))
        }
    }

    private fun hasBuiltInCategoryHint(merchantRaw: String, direction: String): Boolean {
        val m = merchantRaw.lowercase()
        return if (direction == SmsDirection.CREDIT) {
            "salary" in m || "refund" in m
        } else {
            listOf(
                "swiggy", "zomato", "dominos", "kfc", "mcdonald", "starbucks", "cafe", "restaurant", "chai",
                "blinkit", "zepto", "instamart", "bigbasket", "dmart", "grocery", "supermarket", "kirana",
                "uber", "ola", "rapido", "metro", "irctc", "petrol", "fuel", "indian oil", "hpcl",
                "amazon", "flipkart", "myntra", "ajio", "meesho",
                "jio", "airtel", "vi ", "bescom", "electricity", "recharge", "broadband",
                "apollo", "pharmeasy", "1mg", "pharmacy", "hospital", "clinic",
                "netflix", "spotify", "bookmyshow", "pvr", "hotstar"
            ).any { it in m }
        }
    }

    private data class ResolvedCategoryResult(
        val category: CategoryEntity?,
        val categoryKnown: Boolean,
        val isGuess: Boolean
    )

    private fun resolveCategoryLocalAndHint(
        categories: List<CategoryEntity>,
        parsed: ParsedSmsData,
        memoryHit: MerchantMemoryEntity?,
        geminiCatSuggestion: String?,
        geminiCatIsGuess: Boolean,
        desiredKindOverride: String? = null
    ): ResolvedCategoryResult {
        val desiredKind = desiredKindOverride ?: when {
            memoryHit?.type == MerchantMemoryType.INCOME -> CategoryKind.INCOME
            memoryHit?.type == MerchantMemoryType.EXPENSE -> CategoryKind.EXPENSE
            parsed.direction == SmsDirection.CREDIT -> CategoryKind.INCOME
            else -> CategoryKind.EXPENSE
        }

        if (memoryHit != null && memoryHit.category.isNotBlank()) {
            categories.firstOrNull {
                it.kind == desiredKind && it.name.equals(memoryHit.category, ignoreCase = true)
            }?.let { return ResolvedCategoryResult(it, categoryKnown = true, isGuess = false) }
        }

        val merchantLower = parsed.merchantRaw?.lowercase().orEmpty()
        val hintName = if (desiredKind == CategoryKind.EXPENSE) {
            when {
                "swiggy" in merchantLower || "zomato" in merchantLower || "dominos" in merchantLower ||
                    "kfc" in merchantLower || "mcdonald" in merchantLower || "starbucks" in merchantLower ||
                    "cafe" in merchantLower || "restaurant" in merchantLower || "chai" in merchantLower -> "Food & Dining"
                "blinkit" in merchantLower || "zepto" in merchantLower || "instamart" in merchantLower ||
                    "bigbasket" in merchantLower || "dmart" in merchantLower || "grocery" in merchantLower ||
                    "supermarket" in merchantLower || "kirana" in merchantLower -> "Groceries"
                "uber" in merchantLower || "ola" in merchantLower || "rapido" in merchantLower ||
                    "metro" in merchantLower || "irctc" in merchantLower || "petrol" in merchantLower ||
                    "fuel" in merchantLower || "indian oil" in merchantLower || "hpcl" in merchantLower -> "Transport"
                "amazon" in merchantLower || "flipkart" in merchantLower || "myntra" in merchantLower ||
                    "ajio" in merchantLower || "meesho" in merchantLower -> "Shopping"
                "jio" in merchantLower || "airtel" in merchantLower || "vi " in merchantLower ||
                    "bescom" in merchantLower || "electricity" in merchantLower || "recharge" in merchantLower ||
                    "broadband" in merchantLower -> "Bills & Utilities"
                "apollo" in merchantLower || "pharmeasy" in merchantLower || "1mg" in merchantLower ||
                    "pharmacy" in merchantLower || "hospital" in merchantLower || "clinic" in merchantLower -> "Health"
                "netflix" in merchantLower || "spotify" in merchantLower || "bookmyshow" in merchantLower ||
                    "pvr" in merchantLower || "hotstar" in merchantLower -> "Entertainment"
                else -> null
            }
        } else {
            when {
                "salary" in merchantLower -> "Salary"
                "refund" in merchantLower -> "Gift & Refund"
                else -> null
            }
        }
        if (hintName != null) {
            categories.firstOrNull { it.kind == desiredKind && it.name.equals(hintName, ignoreCase = true) }
                ?.let { return ResolvedCategoryResult(it, categoryKnown = true, isGuess = false) }
        }

        if (!geminiCatSuggestion.isNullOrBlank()) {
            categories.firstOrNull { it.kind == desiredKind && it.name.equals(geminiCatSuggestion, ignoreCase = true) }
                ?.let { return ResolvedCategoryResult(it, categoryKnown = true, isGuess = geminiCatIsGuess) }
        }

        val fallback = categories.firstOrNull { it.kind == desiredKind && it.name.contains("Other", true) }
            ?: categories.firstOrNull { it.kind == desiredKind }
        return ResolvedCategoryResult(fallback, categoryKnown = false, isGuess = true)
    }

    private suspend fun createCcBillDueInboxItem(
        smsId: Long,
        sender: String,
        body: String,
        ccDue: CcBillDueInfo,
        accounts: List<AccountEntity>,
        receivedAtMillis: Long,
        simSlot: Int,
        bodySignature: String,
        channel: String
    ): Long {
        val cardLabel = buildString {
            append(ccDue.bankName ?: "Credit Card")
            ccDue.cardLast4?.let { append(" ••$it") }
        }
        val matchedCard = accounts.firstOrNull {
            it.type == AccountType.CREDIT_CARD && !ccDue.cardLast4.isNullOrBlank() && it.last4 == ccDue.cardLast4
        }
        val dueDay = ccDue.dueEpochDay ?: (DateUtils.todayEpochDay() + 15L)
        val cmd = ProposedCommand(
            type = CommandType.REMINDER,
            understood = "Pay $cardLabel bill (${MoneyUtils.formatInr(ccDue.totalDuePaise)})",
            confidence = 0.9,
            amountPaise = ccDue.totalDuePaise,
            accountId = matchedCard?.id,
            accountName = matchedCard?.name ?: cardLabel,
            title = "Pay $cardLabel bill (${MoneyUtils.formatInr(ccDue.totalDuePaise)})",
            dateEpochDay = dueDay,
            timeOfDay = "09:00",
            note = ccDue.minDuePaise?.let { "Min due ${MoneyUtils.formatInr(it)} · SMS statement alert" } ?: "SMS statement alert",
            isLocalFastDraft = true
        )
        val meta = SmsInboxMeta(
            smsId = smsId,
            sender = sender,
            confidence = 90,
            accountLast4 = ccDue.cardLast4,
            parseSource = SmsParseSource.REGEX,
            simSlot = simSlot,
            ccDueAmountPaise = ccDue.totalDuePaise,
            ccDueEpochDay = dueDay,
            isCreditCardBillDue = true,
            bodySignature = bodySignature,
            channel = channel
        )
        val json = SmsInboxMetaCodec.attachToCommandJson(CommandJsonCodec.encode(listOf(cmd)), meta)
        return db.inboxDao().insert(
            InboxItemEntity(
                rawText = body,
                inputType = InboxInputType.TEXT,
                status = InboxStatus.READY_TO_REVIEW,
                parsedJson = json,
                createdAt = receivedAtMillis,
                updatedAt = System.currentTimeMillis(),
                smsId = smsId,
                confidence = 90
            )
        )
    }

    private suspend fun createReadySmsInboxItem(
        smsId: Long,
        sender: String,
        body: String,
        parsed: ParsedSmsData,
        displayMerchant: String?,
        merchantKey: String,
        matchedAccount: AccountEntity?,
        toAccount: AccountEntity?,
        matchedCategory: CategoryEntity?,
        cmdTypeOverride: String,
        personName: String?,
        noteOverride: String?,
        isP2pCandidate: Boolean,
        isUnknownAccount: Boolean,
        suggestedAccountLabel: String?,
        appliedLearnedRule: Boolean = false,
        confidence: Int,
        receivedAtMillis: Long,
        parseSource: String,
        refundOriginalTxId: Long?,
        refundHint: String?,
        balanceReconcileDiffPaise: Long?,
        anomalyAlert: String?,
        simSlot: Int,
        bodySignature: String,
        channel: String
    ): Long {
        val understood = buildString {
            append(MoneyUtils.formatInr(parsed.amountPaise))
            append(
                when (cmdTypeOverride) {
                    CommandType.TRANSFER -> " transfer"
                    CommandType.INCOME -> " received"
                    CommandType.LEND -> " lent"
                    CommandType.BORROW -> " borrowed"
                    CommandType.REPAYMENT_RECEIVED -> " repaid to you"
                    CommandType.REPAYMENT_PAID -> " repayment paid"
                    else -> " spent"
                }
            )
            (personName ?: displayMerchant)?.let { append(" · $it") }
            matchedAccount?.let { append(" (${it.name})") }
            if (cmdTypeOverride == CommandType.TRANSFER && toAccount != null) {
                append(" → ${toAccount.name}")
            }
        }
        val cmd = ProposedCommand(
            type = cmdTypeOverride,
            understood = understood,
            confidence = confidence / 100.0,
            amountPaise = parsed.amountPaise,
            accountId = matchedAccount?.id,
            accountName = matchedAccount?.name,
            toAccountId = toAccount?.id,
            toAccountName = toAccount?.name,
            categoryId = matchedCategory?.id,
            categoryName = matchedCategory?.name,
            personName = personName,
            payee = displayMerchant,
            note = noteOverride ?: buildSmsAutoNote(parsed, sender, channel),
            dateEpochDay = parsed.dateEpochDay,
            isLocalFastDraft = true
        )
        val cmdJson = CommandJsonCodec.encode(listOf(cmd))
        val meta = SmsInboxMeta(
            smsId = smsId,
            sender = sender,
            confidence = confidence,
            direction = parsed.direction,
            merchantKey = merchantKey.takeIf { it.isNotBlank() },
            merchantDisplay = displayMerchant,
            accountLast4 = parsed.accountLast4,
            upiRef = parsed.upiRef,
            paymentMode = parsed.mode,
            isP2pCandidate = isP2pCandidate,
            isUnknownAccount = isUnknownAccount,
            suggestedAccountLabel = suggestedAccountLabel,
            appliedLearnedRule = appliedLearnedRule,
            parseSource = parseSource,
            templateLabel = parsed.templateLabel,
            templateId = parsed.templateId,
            refundOriginalTxId = refundOriginalTxId,
            refundHint = refundHint,
            balanceReconcileDiffPaise = balanceReconcileDiffPaise,
            anomalyAlert = anomalyAlert,
            simSlot = simSlot,
            bodySignature = bodySignature,
            channel = channel
        )
        val enrichedJson = SmsInboxMetaCodec.attachToCommandJson(cmdJson, meta)
        return db.inboxDao().insert(
            InboxItemEntity(
                rawText = body,
                inputType = InboxInputType.TEXT,
                status = InboxStatus.READY_TO_REVIEW,
                parsedJson = enrichedJson,
                createdAt = receivedAtMillis,
                updatedAt = System.currentTimeMillis(),
                smsId = smsId,
                confidence = confidence
            )
        )
    }

    private suspend fun createUnparsedSmsInboxItem(
        smsId: Long,
        sender: String,
        body: String,
        receivedAtMillis: Long,
        simSlot: Int,
        bodySignature: String,
        channel: String
    ): Long {
        val meta = SmsInboxMeta(
            smsId = smsId,
            sender = sender,
            confidence = 0,
            parseSource = if (channel == "NOTIFICATION") SmsParseSource.NOTIFICATION else SmsParseSource.REGEX,
            simSlot = simSlot,
            bodySignature = bodySignature,
            channel = channel
        )
        val metaJson = SmsInboxMetaCodec.attachToCommandJson("{\"commands\":[]}", meta)
        return db.inboxDao().insert(
            InboxItemEntity(
                rawText = body,
                inputType = InboxInputType.TEXT,
                status = InboxStatus.UNPARSED,
                parsedJson = metaJson,
                createdAt = receivedAtMillis,
                updatedAt = System.currentTimeMillis(),
                smsId = smsId,
                confidence = 0
            )
        )
    }

    private fun buildSmsAutoNote(parsed: ParsedSmsData, sender: String, channel: String): String {
        val prefix = if (channel == "NOTIFICATION") "Notif" else "SMS"
        val parts = buildList {
            add("$prefix · ${SmsMessageFilter.extractSenderCore(sender)}")
            if (parsed.mode != SmsPaymentMode.OTHER) add(parsed.mode)
            parsed.accountLast4?.let { add("••$it") }
            parsed.upiRef?.let { add("Ref $it") }
        }
        return parts.joinToString(" · ")
    }
}
