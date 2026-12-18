package com.example.domain.sms

import androidx.room.withTransaction
import com.example.ai.CommandJsonCodec
import com.example.ai.CommandType
import com.example.ai.ProposedCommand
import com.example.ai.SmsAiParser
import com.example.data.local.AccountEntity
import com.example.data.local.CategoryEntity
import com.example.data.local.CategoryKind
import com.example.data.local.InboxInputType
import com.example.data.local.InboxItemEntity
import com.example.data.local.InboxStatus
import com.example.data.local.LedgerEntryEntity
import com.example.data.local.LedgerKind
import com.example.data.local.MerchantMemoryEntity
import com.example.data.local.MerchantMemoryType
import com.example.data.local.SmsPaymentMode
import com.example.data.local.SmsProcessStatus
import com.example.data.local.SmsRawEntity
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

    suspend fun ensureStarterTemplatesSeeded() {
        if (db.parseTemplateDao().count() == 0) {
            db.parseTemplateDao().insertAll(StarterSmsTemplates.defaults())
        }
    }

    suspend fun processIncomingSms(
        sender: String,
        body: String,
        receivedAtMillis: Long,
        requireAutoCaptureEnabled: Boolean = true,
        notifySummary: Boolean = true,
        allowGeminiFallback: Boolean = true
    ): SmsProcessOutcome = processMutex.withLock {
        val currentPrefs = prefs.getCurrent()
        DateUtils.setTimeZoneId(currentPrefs.timeZoneMode.zoneId)

        if (requireAutoCaptureEnabled && !currentPrefs.smsAutoCaptureEnabled) {
            return@withLock SmsProcessOutcome.Skipped("Auto capture disabled")
        }

        val cleanSender = sender.trim()
        val cleanBody = body.trim()
        if (cleanSender.isEmpty() || cleanBody.isEmpty()) {
            return@withLock SmsProcessOutcome.Skipped("Blank SMS")
        }

        ensureStarterTemplatesSeeded()

        val existingRaw = db.smsRawDao().findDuplicateRaw(
            sender = cleanSender,
            body = cleanBody,
            receivedAt = receivedAtMillis
        )
        if (existingRaw != null && existingRaw.processedStatus != SmsProcessStatus.PENDING) {
            return@withLock SmsProcessOutcome.Skipped("Already processed (${existingRaw.processedStatus})")
        }

        val smsId = existingRaw?.id ?: db.smsRawDao().insert(
            SmsRawEntity(
                sender = cleanSender,
                body = cleanBody,
                receivedAt = receivedAtMillis,
                processedStatus = SmsProcessStatus.PENDING
            )
        )

        val trackedRules = SmsTrackedSenderCodec.decode(currentPrefs.smsTrackedSendersJson)
        val filterDecision = SmsMessageFilter.evaluate(cleanSender, cleanBody, trackedRules)
        if (filterDecision is SmsFilterDecision.Ignore) {
            db.smsRawDao().updateStatus(smsId, SmsProcessStatus.IGNORED)
            return@withLock SmsProcessOutcome.Ignored(smsId, filterDecision.reason)
        }

        val keep = filterDecision as SmsFilterDecision.Keep
        registerTrackedSenderIfMissing(trackedRules, keep)

        val accounts = db.accountDao().getAll().filter { !it.archived }
        val categories = db.categoryDao().getAll()

        // Layer A: On-device regex templates
        val templates = db.parseTemplateDao().getAll()
        var parsed = SmsRegexEngine.parseWithTemplates(
            sender = cleanSender,
            body = cleanBody,
            receivedAtMillis = receivedAtMillis,
            templates = templates
        )

        var geminiCatSuggestion: String? = null
        var geminiCatIsGuess = true
        var geminiIsLikelyPerson = false
        var geminiConfidenceOverride: Int? = null

        // Layer B: Gemini fallback ONLY when no regex template matched (and NEVER for OTP/ignored SMS)
        if (parsed == null && allowGeminiFallback && smsAiParser != null && (connectivity?.checkOnlineNow() != false)) {
            val aiResult = smsAiParser.parseUnmatchedSms(
                sender = cleanSender,
                body = cleanBody,
                receivedAtMillis = receivedAtMillis,
                categories = categories
            )
            if (aiResult != null) {
                parsed = aiResult.parsed
                geminiCatSuggestion = aiResult.suggestedCategoryName
                geminiCatIsGuess = aiResult.isCategoryGuess
                geminiIsLikelyPerson = aiResult.isLikelyPerson
                geminiConfidenceOverride = aiResult.geminiConfidence

                val learnedTemplate = RegexTemplateSynthesizer.synthesize(
                    sender = cleanSender,
                    body = cleanBody,
                    receivedAtMillis = receivedAtMillis,
                    parsed = aiResult.parsed,
                    rawDateTimeSnippet = aiResult.rawDateTimeSnippet
                )
                if (learnedTemplate != null && templates.none { it.regex == learnedTemplate.regex }) {
                    db.parseTemplateDao().insert(learnedTemplate)
                }
            }
        }

        // Look up message-level learned rule early so unparseable formats can also recover offline
        val preMsgRule = smsEditLearner.findMatchingRule(cleanSender, cleanBody, parsed?.merchantRaw)
        if (parsed == null && preMsgRule != null && preMsgRule.kind == SmsEditRuleKind.MESSAGE) {
            parsed = SmsEditRuleCodec.synthesizeMinimalParsedFromRule(
                sender = cleanSender,
                body = cleanBody,
                receivedAtMillis = receivedAtMillis,
                rule = preMsgRule
            )
        }

        if (parsed == null) {
            val inboxId = createUnparsedSmsInboxItem(
                smsId = smsId,
                sender = cleanSender,
                body = cleanBody,
                receivedAtMillis = receivedAtMillis
            )
            db.smsRawDao().updateStatus(smsId, SmsProcessStatus.NEEDS_REVIEW)
            if (notifySummary) refreshDailySummaryNotification()
            return@withLock SmsProcessOutcome.NeedsReview(
                smsId = smsId,
                inboxId = inboxId,
                confidence = 0,
                reason = "Needs review (no template match)"
            )
        }

        val accountMapping = SmsSmartRulesEngine.mapAccount(accounts, parsed)
        var matchedAccount = accountMapping.account
        val merchantKey = MerchantNormalizer.normalizeKey(parsed.merchantRaw)
        var displayMerchant = MerchantNormalizer.toDisplayName(parsed.merchantRaw) ?: parsed.merchantRaw

        // Smart Rule 1: Deduplication against saved transactions (UPI Ref first, then ±5m window)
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
            db.smsRawDao().updateStatus(smsId, SmsProcessStatus.MERGED_DUPLICATE)
            return@withLock SmsProcessOutcome.Ignored(smsId, "Merged duplicate transaction #${duplicateTx.id}")
        }

        // Also avoid queuing a duplicate SMS Inbox item for the exact same UPI payment while pending approval
        if (!parsed.upiRef.isNullOrBlank()) {
            val pendingWithSameRef = db.inboxDao().getAll().any { item ->
                item.smsId != null &&
                    item.status in setOf(InboxStatus.READY_TO_REVIEW, InboxStatus.UNPARSED) &&
                    SmsInboxMetaCodec.extractFromCommandJson(item.parsedJson)?.upiRef == parsed.upiRef
            }
            if (pendingWithSameRef) {
                db.smsRawDao().updateStatus(smsId, SmsProcessStatus.MERGED_DUPLICATE)
                return@withLock SmsProcessOutcome.Ignored(smsId, "Merged duplicate alert (UPI Ref ${parsed.upiRef})")
            }
        }

        // Smart Rule 2: Refund / Reversal detection (queued to Inbox for user approval — never auto-deletes)
        var refundHintNote: String? = null
        if (parsed.isRefundOrReversal && parsed.direction == SmsDirection.CREDIT) {
            val recentExpenses = db.transactionDao().findRecentExpensesForRefundMatch(parsed.dateEpochDay - 30L)
            val refundMatch = SmsSmartRulesEngine.matchRefundToOriginalDebit(
                recentExpenses = recentExpenses,
                refundSms = parsed,
                resolvedAccountId = matchedAccount?.id
            )
            if (refundMatch != null) {
                val origLabel = refundMatch.originalTx.payee?.takeIf { it.isNotBlank() } ?: "expense"
                refundHintNote = "Refund for ${MoneyUtils.formatInr(refundMatch.originalTx.amountPaise)} ($origLabel)"
            }
        }

        // Check learned edit rules (user edits from ReviewSheet / AddSheet) & merchant_memory
        val learnedRule = smsEditLearner.findMatchingRule(cleanSender, cleanBody, parsed.merchantRaw)
        val memoryHit: MerchantMemoryEntity? = if (merchantKey.isNotEmpty()) merchantMemory.lookup(parsed.merchantRaw) else null
        val merchantKnown = learnedRule != null || memoryHit != null

        if (learnedRule != null && !learnedRule.preferredPayee.isNullOrBlank()) {
            displayMerchant = learnedRule.preferredPayee
        } else if (memoryHit != null && memoryHit.displayName.isNotBlank()) {
            displayMerchant = memoryHit.displayName
        }

        // Smart Rule 3: Detect ATM withdrawal, Credit Card bill payment, or internal self-transfer
        val specialTransfer = SmsSmartRulesEngine.resolveSpecialTransfer(
            accounts = accounts,
            parsed = parsed,
            primaryAccount = matchedAccount,
            body = cleanBody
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

        // Apply user-learned account preference (explicit ACCOUNT last4/sender rules first, then edit rules)
        var unknownAccountFlag = accountMapping.isUnknownLast4
        var accountLearnedApplied = false
        val learnedAccountRule = smsEditLearner.findLearnedAccountRule(
            sender = cleanSender,
            body = cleanBody,
            last4 = parsed.accountLast4,
            merchantRaw = parsed.merchantRaw
        )
        if (learnedAccountRule?.preferredAccountId != null) {
            val learnedAcc = accounts.firstOrNull { it.id == learnedAccountRule.preferredAccountId }
            if (learnedAcc != null) {
                val isExactAccountRule = learnedAccountRule.kind == SmsEditRuleKind.ACCOUNT
                val compatibleLast4 = isExactAccountRule ||
                    parsed.accountLast4 == null ||
                    SmsEditRuleCodec.normalizeLast4(learnedAccountRule.sourceAccountLast4) ==
                        SmsEditRuleCodec.normalizeLast4(parsed.accountLast4) ||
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
            val learnedAcc = accounts.firstOrNull { it.id == learnedRule.preferredAccountId }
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
            accounts.firstOrNull { it.id == tid }
        }

        // Resolve category: Learned edit rule -> merchant_memory -> keyword hints -> Gemini guess
        val desiredCatKind = if (resolvedCmdType == CommandType.INCOME) CategoryKind.INCOME else CategoryKind.EXPENSE
        val learnedCategory = if (!isTransferLike && !isLedgerType && !learnedRule?.preferredCategoryName.isNullOrBlank()) {
            categories.firstOrNull {
                it.kind == desiredCatKind && it.name.equals(learnedRule!!.preferredCategoryName, ignoreCase = true)
            }
        } else null

        val (matchedCategory, categoryKnown, isCategoryGuess) = if (learnedCategory != null) {
            ResolvedCategoryResult(learnedCategory, categoryKnown = true, isGuess = false)
        } else if (isTransferLike || isLedgerType) {
            ResolvedCategoryResult(null, categoryKnown = true, isGuess = false)
        } else {
            resolveCategoryWithMemoryAndAi(
                categories = categories,
                parsed = parsed,
                memoryHit = memoryHit,
                geminiCatSuggestion = geminiCatSuggestion,
                geminiCatIsGuess = geminiCatIsGuess,
                allowAiCategoryGuess = allowGeminiFallback && smsAiParser != null && (connectivity?.checkOnlineNow() != false),
                desiredKindOverride = desiredCatKind
            )
        }

        val heuristicPerson = MerchantNormalizer.isLikelyPersonName(parsed.merchantRaw, parsed.mode, cleanBody)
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
        if (hasAnyLearnedRule) {
            confidence = confidence.coerceAtLeast(88)
        }
        if (isCategoryGuess && categoryKnown && !isTransferLike && !isLedgerType) {
            confidence = (confidence - 8).coerceAtLeast(35)
        }
        if (isP2pUnlearned || unknownAccountFlag) {
            confidence = confidence.coerceAtMost(74)
        }

        val transferFrom = if (isTransferLike) (matchedAccount ?: specialTransfer?.fromAccount) else matchedAccount
        val transferTo = if (isTransferLike) (learnedToAccount ?: specialTransfer?.toAccount) else null
        val personForInbox = if (isLedgerType) {
            learnedRule?.preferredPersonName ?: displayMerchant
        } else null
        val noteForInbox = learnedRule?.preferredNote ?: specialTransfer?.note ?: refundHintNote

        // Inbox-first policy: EVERY SMS draft goes to Inbox for user approval / editing.
        // Edits made during approval are learned and applied automatically to future matching SMS.
        val inboxId = createReadySmsInboxItem(
            smsId = smsId,
            sender = cleanSender,
            body = cleanBody,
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
            receivedAtMillis = receivedAtMillis
        )
        db.smsRawDao().updateStatus(smsId, SmsProcessStatus.NEEDS_REVIEW)
        if (notifySummary) refreshDailySummaryNotification()
        return@withLock SmsProcessOutcome.NeedsReview(
            smsId = smsId,
            inboxId = inboxId,
            confidence = confidence,
            reason = when {
                unknownAccountFlag -> "Unknown account ••${parsed.accountLast4}"
                isP2pUnlearned -> "Confirm Expense or Ledger for $displayMerchant"
                hasAnyLearnedRule -> "Ready for approval (learned rule applied)"
                else -> "Ready in Inbox for approval"
            }
        )
    }

    /**
     * Links an unknown 4-digit SMS account suffix to an existing account OR creates a new account with [last4],
     * remembers the mapping for future SMS, updates ALL matching pending SMS items already in Inbox,
     * and immediately confirms & saves the current [inboxItemId].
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
                        type = newAccountType ?: com.example.data.local.AccountType.BANK,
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
                                appliedLearnedRule = true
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
            body = triggerItem.rawText,
            accountId = targetAcc.id,
            accountName = targetAcc.name,
            cmdTypeHint = triggerCmdType
        )

        val updatedOther = applyLearnedAccountToPendingInbox(
            account = targetAcc,
            sender = triggerSender,
            last4 = triggerLast4,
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
     * Propagates a newly linked/edited account choice across all pending SMS Inbox drafts
     * that share the same 4-digit account/card suffix (or the same sender when no last4 is present).
     */
    suspend fun applyLearnedAccountToPendingInbox(
        account: AccountEntity,
        sender: String,
        last4: String?,
        excludeInboxId: Long? = null
    ): Int {
        val cleanLast4 = SmsEditRuleCodec.normalizeLast4(last4 ?: account.last4)
        val targetSenderCore = SmsMessageFilter.extractSenderCore(sender)
        if (cleanLast4 == null && targetSenderCore.isBlank()) return 0

        val allInbox = db.inboxDao().getAll()
        val pendingSms = allInbox.filter {
            it.id != excludeInboxId &&
                it.smsId != null &&
                it.status in setOf(InboxStatus.READY_TO_REVIEW, InboxStatus.UNPARSED)
        }
        if (pendingSms.isEmpty()) return 0

        var updatedCount = 0
        db.withTransaction {
            for (item in pendingSms) {
                val rawParsedJson = item.parsedJson ?: continue
                val meta = SmsInboxMetaCodec.extractFromCommandJson(rawParsedJson) ?: continue
                val itemLast4 = SmsEditRuleCodec.normalizeLast4(meta.accountLast4)
                val itemSenderCore = SmsMessageFilter.extractSenderCore(meta.sender)

                val matches = if (cleanLast4 != null) {
                    itemLast4 == cleanLast4 && (
                        targetSenderCore.isBlank() ||
                            itemSenderCore.isBlank() ||
                            itemSenderCore.equals(targetSenderCore, ignoreCase = true) ||
                            meta.isUnknownAccount
                        )
                } else {
                    itemLast4 == null &&
                        targetSenderCore.isNotBlank() &&
                        itemSenderCore.equals(targetSenderCore, ignoreCase = true) &&
                        (meta.isUnknownAccount || CommandJsonCodec.decodeStrict(rawParsedJson)?.firstOrNull()?.accountId == null)
                }
                if (!matches) continue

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
                    confidence = newConf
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
        }?.id ?: accounts.firstOrNull()?.id ?: return null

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
        val savedTxId = db.withTransaction {
            val tx = TransactionEntity(
                type = txType,
                amountPaise = amt,
                accountId = accId,
                toAccountId = toAccId,
                categoryId = matchedCat?.id,
                payee = first.payee,
                note = first.note,
                dateEpochDay = first.dateEpochDay ?: DateUtils.todayEpochDay(),
                sourceInboxId = item.id,
                source = if (item.smsId != null) TransactionSource.SMS else TransactionSource.MANUAL,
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
                db.smsRawDao().updateStatus(sId, SmsProcessStatus.CONFIRMED)
            }
            txId
        }
        if (!first.payee.isNullOrBlank() && matchedCat != null && txType != TransactionType.TRANSFER) {
            merchantMemory.rememberCategory(first.payee, matchedCat.name, txType)
        }
        if (txType == TransactionType.EXPENSE && matchedCat != null) {
            inboxPipeline.evaluateBudgets(setOf(matchedCat.id))
        }
        refreshDailySummaryNotification()
        return savedTxId
    }

    suspend fun undoAutoSavedTransaction(txId: Long): Boolean {
        val existing = db.transactionDao().getById(txId) ?: return false
        db.withTransaction {
            db.transactionDao().deleteById(txId)
            existing.smsId?.let { smsId ->
                db.smsRawDao().updateStatus(smsId, SmsProcessStatus.UNDONE)
            }
        }
        refreshDailySummaryNotification()
        return true
    }

    suspend fun wipeAllRawSms(): Int {
        val count = db.smsRawDao().getAll().size
        db.smsRawDao().deleteAll()
        refreshDailySummaryNotification()
        return count
    }

    suspend fun refreshDailySummaryNotification() {
        val userPrefs = prefs.getCurrent()
        if (!userPrefs.smsAutoCaptureEnabled) return
        val todayStart = DateUtils.epochDayToStartMillis(DateUtils.todayEpochDay())
        val todayEnd = todayStart + 86_400_000L - 1L

        val todaySms = db.smsRawDao().getBetween(todayStart, todayEnd)
        val autoSavedCount = todaySms.count { it.processedStatus == SmsProcessStatus.AUTO_SAVED }
        val pendingInboxSms = db.inboxDao().getAll().filter {
            it.smsId != null && (it.status == InboxStatus.READY_TO_REVIEW || it.status == InboxStatus.UNPARSED)
        }
        val needsReviewCount = pendingInboxSms.size
        if (autoSavedCount == 0 && needsReviewCount == 0) {
            notifications.cancelSmsDailySummaryNotification()
            return
        }
        val latestAuto = if (autoSavedCount > 0) db.transactionDao().getRecentAutoSaved(1).firstOrNull() else null
        val latestDesc = latestAuto?.let { tx ->
            val amt = MoneyUtils.formatInr(tx.amountPaise)
            val who = tx.payee?.takeIf { it.isNotBlank() } ?: tx.note?.takeIf { it.isNotBlank() } ?: "Transaction"
            "$amt · $who"
        } ?: pendingInboxSms.firstOrNull()?.let { item ->
            val firstCmd = item.parsedJson?.let { CommandJsonCodec.decodeStrict(it) }?.firstOrNull()
            firstCmd?.understood?.takeIf { it.isNotBlank() }
                ?: item.rawText.trim().replace('\n', ' ').take(60)
        }
        notifications.showSmsDailySummaryNotification(
            autoSavedCount = autoSavedCount,
            needsReviewCount = needsReviewCount,
            latestAutoTxId = latestAuto?.id,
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

    private data class ResolvedCategoryResult(
        val category: CategoryEntity?,
        val categoryKnown: Boolean,
        val isGuess: Boolean
    )

    private suspend fun resolveCategoryWithMemoryAndAi(
        categories: List<CategoryEntity>,
        parsed: ParsedSmsData,
        memoryHit: MerchantMemoryEntity?,
        geminiCatSuggestion: String?,
        geminiCatIsGuess: Boolean,
        allowAiCategoryGuess: Boolean,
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

        var aiCat = geminiCatSuggestion
        var aiGuess = geminiCatIsGuess
        if (aiCat.isNullOrBlank() && allowAiCategoryGuess && !parsed.merchantRaw.isNullOrBlank() && smsAiParser != null) {
            val pair = smsAiParser.suggestCategoryForMerchant(parsed.merchantRaw, parsed.direction, categories)
            aiCat = pair.first
            aiGuess = pair.second
        }
        if (!aiCat.isNullOrBlank()) {
            categories.firstOrNull { it.kind == desiredKind && it.name.equals(aiCat, ignoreCase = true) }
                ?.let { return ResolvedCategoryResult(it, categoryKnown = true, isGuess = aiGuess) }
        }

        val fallback = categories.firstOrNull { it.kind == desiredKind && it.name.contains("Other", true) }
            ?: categories.firstOrNull { it.kind == desiredKind }
        return ResolvedCategoryResult(fallback, categoryKnown = false, isGuess = true)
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
        receivedAtMillis: Long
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
            note = noteOverride ?: buildSmsAutoNote(parsed, sender),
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
            appliedLearnedRule = appliedLearnedRule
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
        receivedAtMillis: Long
    ): Long {
        val meta = SmsInboxMeta(
            smsId = smsId,
            sender = sender,
            confidence = 0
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

    private fun buildSmsAutoNote(parsed: ParsedSmsData, sender: String): String {
        val parts = buildList {
            add("SMS · ${SmsMessageFilter.extractSenderCore(sender)}")
            if (parsed.mode != SmsPaymentMode.OTHER) add(parsed.mode)
            parsed.accountLast4?.let { add("••$it") }
            parsed.upiRef?.let { add("Ref $it") }
        }
        return parts.joinToString(" · ")
    }
}
