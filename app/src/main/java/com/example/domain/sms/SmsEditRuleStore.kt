package com.example.domain.sms

import com.example.ai.CommandType
import com.example.ai.ProposedCommand
import com.example.data.local.CategoryEntity
import com.example.data.local.InboxItemEntity
import com.example.data.local.LedgerEntryEntity
import com.example.data.local.LedgerKind
import com.example.data.local.MerchantMemoryType
import com.example.data.local.SmsEditRuleEntity
import com.example.data.local.SmsPaymentMode
import com.example.data.local.TransactionEntity
import com.example.data.local.TransactionType
import com.example.data.local.XTrackDatabase
import com.example.data.prefs.PreferencesRepository
import com.example.domain.util.DateUtils

object SmsEditRuleKind {
    const val MESSAGE = "MESSAGE"
    const val MERCHANT = "MERCHANT"
    const val ACCOUNT = "ACCOUNT"
}

data class SmsEditRule(
    val id: String,
    val kind: String, // MESSAGE | MERCHANT | ACCOUNT
    val signature: String,
    val targetCommandType: String,
    val preferredPayee: String? = null,
    val preferredCategoryName: String? = null,
    val preferredAccountId: Long? = null,
    val preferredAccountName: String? = null,
    val preferredToAccountId: Long? = null,
    val preferredToAccountName: String? = null,
    val preferredPersonName: String? = null,
    val preferredNote: String? = null,
    val sourceAccountLast4: String? = null,
    val sampleSnippet: String? = null,
    val hitCount: Int = 1,
    val updatedAtMillis: Long = System.currentTimeMillis()
)

object SmsEditRuleCodec {

    private val BAL_CLAUSE_REGEX = Regex(
        "(?:avl|avbl|available)\\s*(?:bal(?:ance)?|lmt|limit)\\s*(?:is|:)?\\s*(?:rs\\.?|inr|₹)?\\s*[\\d,]+(?:\\.\\d{1,2})?",
        RegexOption.IGNORE_CASE
    )
    private val INR_AMOUNT_REGEX = Regex(
        "(?:rs\\.?|inr|₹)\\s*[\\d,]+(?:\\.\\d{1,2})?",
        RegexOption.IGNORE_CASE
    )
    private val INR_CAPTURE_REGEX = Regex(
        "(?:rs\\.?|inr|₹)\\s*([\\d,]+(?:\\.\\d{1,2})?)",
        RegexOption.IGNORE_CASE
    )
    private val BARE_AMOUNT_REGEX = Regex("\\b([1-9]\\d{0,6}(?:,\\d{2,3})*(?:\\.\\d{1,2})?)\\b")
    private val DATE_SLASH_REGEX = Regex("\\b\\d{1,2}[/-]\\d{1,2}[/-]\\d{2,4}\\b")
    private val DATE_ISO_REGEX = Regex("\\b\\d{4}[/-]\\d{1,2}[/-]\\d{1,2}\\b")
    private val DATE_MON_REGEX = Regex(
        "\\b\\d{1,2}[-\\s]?(?:jan|feb|mar|apr|may|jun|jul|aug|sep|sept|oct|nov|dec)[a-z]*[-\\s]?\\d{0,4}\\b",
        RegexOption.IGNORE_CASE
    )
    private val TIME_REGEX = Regex("\\b\\d{1,2}:\\d{2}(?::\\d{2})?(?:\\s*(?:am|pm))?\\b", RegexOption.IGNORE_CASE)
    private val ACC_CLAUSE_REGEX = Regex(
        "\\b(?:a/c|acct|account|card)\\s*(?:no\\.?|ending(?:\\s+with)?)?\\s*[x*]*\\d{2,4}\\b",
        RegexOption.IGNORE_CASE
    )
    private val MASKED_DIGITS_REGEX = Regex("[x*]{2,}\\d{2,4}\\b", RegexOption.IGNORE_CASE)
    private val LONG_REF_REGEX = Regex("\\b(?:[a-z]{0,4}\\d{6,}[a-z0-9]*|\\d{5,})\\b", RegexOption.IGNORE_CASE)
    private val STANDALONE_NUM_REGEX = Regex("\\b\\d+(?:\\.\\d{1,2})?\\b")
    private val NOISE_PUNCT_REGEX = Regex("[^A-Z0-9<>\\s]+")
    private val MULTI_SPACE_REGEX = Regex("\\s+")

    /**
     * Builds a normalized structural signature for an SMS ("that kind of message"),
     * stripping variable amounts, dates, times, refs, balances, and masked account numbers
     * while preserving bank sender and merchant/wording tokens.
     */
    fun buildMessageSignature(sender: String, body: String): String {
        val senderCore = SmsMessageFilter.extractSenderCore(sender).ifBlank {
            sender.trim().uppercase().ifBlank { "SMS" }
        }
        var s = body.trim()
        s = BAL_CLAUSE_REGEX.replace(s, " BALTOKEN ")
        s = INR_AMOUNT_REGEX.replace(s, " AMTTOKEN ")
        s = DATE_SLASH_REGEX.replace(s, " DATETOKEN ")
        s = DATE_ISO_REGEX.replace(s, " DATETOKEN ")
        s = DATE_MON_REGEX.replace(s, " DATETOKEN ")
        s = TIME_REGEX.replace(s, " TIMETOKEN ")
        s = ACC_CLAUSE_REGEX.replace(s, " ACCTOKEN ")
        s = MASKED_DIGITS_REGEX.replace(s, " ACCTOKEN ")
        s = LONG_REF_REGEX.replace(s, " REFTOKEN ")
        s = STANDALONE_NUM_REGEX.replace(s, " NUMTOKEN ")
        val upper = s.uppercase()
            .let { NOISE_PUNCT_REGEX.replace(it, " ") }
            .let { MULTI_SPACE_REGEX.replace(it, " ") }
            .trim()
            .take(180)
        return "$senderCore|$upper"
    }

    /**
     * Best-effort deterministic extraction when starter templates + Gemini didn't match,
     * enabled because the user previously manually edited/filed this exact message shape.
     */
    fun synthesizeMinimalParsedFromRule(
        sender: String,
        body: String,
        receivedAtMillis: Long,
        rule: SmsEditRule
    ): ParsedSmsData? {
        val bodyWithoutBal = BAL_CLAUSE_REGEX.replace(body, " ")
        val amountStr = INR_CAPTURE_REGEX.find(bodyWithoutBal)?.groupValues?.getOrNull(1)
            ?: BARE_AMOUNT_REGEX.find(bodyWithoutBal)?.groupValues?.getOrNull(1)
            ?: return null
        val amountPaise = SmsRegexEngine.parseInrAmountToPaise(amountStr) ?: return null
        if (amountPaise <= 0L) return null

        val directionFromRule = when (rule.targetCommandType) {
            CommandType.INCOME, CommandType.BORROW, CommandType.REPAYMENT_RECEIVED -> SmsDirection.CREDIT
            else -> SmsDirection.DEBIT
        }
        val direction = SmsRegexEngine.normalizeDirection("", body) ?: directionFromRule

        val last4 = Regex("(?:A/c|Acct|Account|Card)\\s*(?:No\\.?|ending(?:\\s+with)?)?\\s*[Xx*]*(\\d{4})\\b", RegexOption.IGNORE_CASE)
            .find(body)?.groupValues?.getOrNull(1)
        val upiRef = Regex("(?:UPI\\s*(?:Ref(?:\\s*No\\.?|\\s*ID)?|Txn\\s*ID)|UTR|Ref(?:\\s*No\\.?|no)?)[:\\s#-]*([0-9]{10,16}|[A-Za-z0-9]{10,22})", RegexOption.IGNORE_CASE)
            .find(body)?.groupValues?.getOrNull(1)

        return ParsedSmsData(
            amountPaise = amountPaise,
            direction = direction,
            accountLast4 = last4,
            merchantRaw = rule.preferredPayee ?: rule.preferredPersonName,
            dateEpochDay = DateUtils.epochDayFromMillis(receivedAtMillis),
            timestampMillis = receivedAtMillis,
            upiRef = upiRef,
            mode = SmsRegexEngine.normalizePaymentMode(null, body, upiRef, SmsMessageFilter.inferBankDisplayName(sender, body)),
            bankHint = SmsMessageFilter.inferBankDisplayName(sender, body),
            templateQualityScore = 40
        )
    }

    fun normalizeLast4(raw: String?): String? =
        raw?.filter { it.isDigit() }?.takeLast(4)?.takeIf { it.length == 4 }

    fun buildAccountLast4Signature(sender: String, last4: String): String {
        val clean4 = normalizeLast4(last4) ?: last4.trim().takeLast(4)
        val senderCore = SmsMessageFilter.extractSenderCore(sender).ifBlank { "ANY" }
        return "L4|$senderCore|$clean4"
    }

    fun buildAccountSenderSignature(sender: String): String {
        val senderCore = SmsMessageFilter.extractSenderCore(sender).ifBlank {
            sender.trim().uppercase().ifBlank { "SMS" }
        }
        return "SND|$senderCore"
    }

    /**
     * Resolves a user-remembered account/card rule for this SMS.
     * Prioritizes exact (sender + last4) -> matching last4 -> exact message pattern (when compatible) -> sender/merchant fallback.
     */
    fun findLearnedAccountRule(
        rules: List<SmsEditRule>,
        sender: String,
        body: String,
        last4: String?,
        merchantRaw: String?
    ): SmsEditRule? {
        val withAcc = rules.filter { it.preferredAccountId != null }
        if (withAcc.isEmpty()) return null

        val senderCore = SmsMessageFilter.extractSenderCore(sender)
        val clean4 = normalizeLast4(last4)

        // 1. Exact (sender + last4) account rule — prevents cross-bank last4 collision!
        if (clean4 != null) {
            val exactL4Sig = buildAccountLast4Signature(sender, clean4)
            withAcc.firstOrNull { it.kind == SmsEditRuleKind.ACCOUNT && it.signature == exactL4Sig }
                ?.let { return it }
            // Only match another bank's L4 rule if sender itself is blank/generic
            if (senderCore.isBlank() || senderCore == "ANY" || senderCore == "SMS") {
                withAcc.firstOrNull {
                    it.kind == SmsEditRuleKind.ACCOUNT &&
                        it.signature.startsWith("L4|") &&
                        normalizeLast4(it.sourceAccountLast4) == clean4
                }?.let { return it }
            }
        }

        // 2. Exact normalized body-shape rule (also supports creating a new account for an SMS body and auto-assigning next time!)
        val msgSig = buildMessageSignature(sender, body)
        withAcc.firstOrNull { rule ->
            (rule.kind == SmsEditRuleKind.MESSAGE || rule.kind == SmsEditRuleKind.ACCOUNT) &&
                rule.signature == msgSig &&
                (clean4 == null ||
                    normalizeLast4(rule.sourceAccountLast4) == null ||
                    normalizeLast4(rule.sourceAccountLast4) == clean4)
        }?.let { return it }

        // 3. Sender-only or merchant fallback when no last4 is present
        if (clean4 == null) {
            val sndSig = buildAccountSenderSignature(sender)
            withAcc.firstOrNull { it.kind == SmsEditRuleKind.ACCOUNT && it.signature == sndSig }
                ?.let { return it }

            val mKey = MerchantNormalizer.normalizeKey(merchantRaw)
            if (mKey.isNotEmpty()) {
                withAcc.firstOrNull {
                    it.kind == SmsEditRuleKind.MERCHANT &&
                        (it.signature == mKey || MerchantNormalizer.tokenSimilarity(it.signature, mKey) >= 0.85)
                }?.let { return it }
            }
        }
        return null
    }

    fun findBestMatch(
        rules: List<SmsEditRule>,
        sender: String,
        body: String,
        merchantRaw: String?
    ): SmsEditRule? {
        if (rules.isEmpty()) return null
        val msgSig = buildMessageSignature(sender, body)
        rules.firstOrNull { it.kind == SmsEditRuleKind.MESSAGE && it.signature == msgSig }
            ?.let { return it }

        val mKey = MerchantNormalizer.normalizeKey(merchantRaw)
        if (mKey.isNotEmpty()) {
            rules.firstOrNull { it.kind == SmsEditRuleKind.MERCHANT && it.signature == mKey }
                ?.let { return it }
            rules.firstOrNull {
                it.kind == SmsEditRuleKind.MERCHANT &&
                    MerchantNormalizer.tokenSimilarity(it.signature, mKey) >= 0.85
            }?.let { return it }
        }
        return null
    }

    fun encode(rules: List<SmsEditRule>): String {
        if (rules.isEmpty()) return "[]"
        return buildString {
            append('[')
            rules.forEachIndexed { idx, r ->
                if (idx > 0) append(',')
                val map = linkedMapOf(
                    "id" to r.id,
                    "kind" to r.kind,
                    "signature" to r.signature,
                    "targetCommandType" to r.targetCommandType,
                    "hitCount" to r.hitCount.toString(),
                    "updatedAtMillis" to r.updatedAtMillis.toString()
                )
                r.preferredPayee?.let { map["preferredPayee"] = it }
                r.preferredCategoryName?.let { map["preferredCategoryName"] = it }
                r.preferredAccountId?.let { map["preferredAccountId"] = it.toString() }
                r.preferredAccountName?.let { map["preferredAccountName"] = it }
                r.preferredToAccountId?.let { map["preferredToAccountId"] = it.toString() }
                r.preferredToAccountName?.let { map["preferredToAccountName"] = it }
                r.preferredPersonName?.let { map["preferredPersonName"] = it }
                r.preferredNote?.let { map["preferredNote"] = it }
                r.sourceAccountLast4?.let { map["sourceAccountLast4"] = it }
                r.sampleSnippet?.let { map["sampleSnippet"] = it }
                append(SmsFieldMapCodec.encode(map))
            }
            append(']')
        }
    }

    fun decode(json: String): List<SmsEditRule> {
        val trimmed = json.trim()
        if (trimmed.isEmpty() || trimmed == "[]") return emptyList()
        val list = mutableListOf<SmsEditRule>()
        var idx = 0
        while (idx < trimmed.length) {
            val open = trimmed.indexOf('{', idx)
            if (open < 0) break
            val close = findObjectEnd(trimmed, open)
            if (close < 0) break
            val obj = trimmed.substring(open, close + 1)
            val map = SmsFieldMapCodec.decode(obj)
            val id = map["id"].orEmpty().trim()
            val kind = map["kind"].orEmpty().trim()
            val sig = map["signature"].orEmpty().trim()
            val targetType = map["targetCommandType"].orEmpty().trim()
            if (id.isNotEmpty() && sig.isNotEmpty() && targetType.isNotEmpty()) {
                list.add(
                    SmsEditRule(
                        id = id,
                        kind = kind.ifBlank { SmsEditRuleKind.MESSAGE },
                        signature = sig,
                        targetCommandType = targetType,
                        preferredPayee = map["preferredPayee"]?.takeIf { it.isNotBlank() },
                        preferredCategoryName = map["preferredCategoryName"]?.takeIf { it.isNotBlank() },
                        preferredAccountId = map["preferredAccountId"]?.toLongOrNull(),
                        preferredAccountName = map["preferredAccountName"]?.takeIf { it.isNotBlank() },
                        preferredToAccountId = map["preferredToAccountId"]?.toLongOrNull(),
                        preferredToAccountName = map["preferredToAccountName"]?.takeIf { it.isNotBlank() },
                        preferredPersonName = map["preferredPersonName"]?.takeIf { it.isNotBlank() },
                        preferredNote = map["preferredNote"]?.takeIf { it.isNotBlank() },
                        sourceAccountLast4 = map["sourceAccountLast4"]?.takeIf { it.isNotBlank() },
                        sampleSnippet = map["sampleSnippet"]?.takeIf { it.isNotBlank() },
                        hitCount = map["hitCount"]?.toIntOrNull() ?: 1,
                        updatedAtMillis = map["updatedAtMillis"]?.toLongOrNull() ?: 0L
                    )
                )
            }
            idx = close + 1
        }
        return list
    }

    private fun findObjectEnd(s: String, start: Int): Int {
        var inQuotes = false
        var escaped = false
        for (i in start until s.length) {
            val c = s[i]
            if (escaped) {
                escaped = false
                continue
            }
            if (c == '\\') {
                escaped = true
                continue
            }
            if (c == '"') {
                inQuotes = !inQuotes
                continue
            }
            if (!inQuotes && c == '}') return i
        }
        return -1
    }
}

class SmsEditLearner(
    private val db: XTrackDatabase,
    private val prefs: PreferencesRepository,
    private val merchantMemory: MerchantMemoryManager = MerchantMemoryManager(db)
) {
    private var migratedLegacy = false

    private fun SmsEditRuleEntity.toDomain() = SmsEditRule(
        id = id, kind = kind, signature = signature, targetCommandType = targetCommandType,
        preferredPayee = preferredPayee, preferredCategoryName = preferredCategoryName,
        preferredAccountId = preferredAccountId, preferredAccountName = preferredAccountName,
        preferredToAccountId = preferredToAccountId, preferredToAccountName = preferredToAccountName,
        preferredPersonName = preferredPersonName, preferredNote = preferredNote,
        sourceAccountLast4 = sourceAccountLast4, sampleSnippet = sampleSnippet,
        hitCount = hitCount, updatedAtMillis = updatedAtMillis
    )

    private fun SmsEditRule.toEntity() = SmsEditRuleEntity(
        id = id, kind = kind, signature = signature, targetCommandType = targetCommandType,
        preferredPayee = preferredPayee, preferredCategoryName = preferredCategoryName,
        preferredAccountId = preferredAccountId, preferredAccountName = preferredAccountName,
        preferredToAccountId = preferredToAccountId, preferredToAccountName = preferredToAccountName,
        preferredPersonName = preferredPersonName, preferredNote = preferredNote,
        sourceAccountLast4 = sourceAccountLast4, sampleSnippet = sampleSnippet,
        hitCount = hitCount, updatedAtMillis = updatedAtMillis
    )

    private suspend fun ensureMigratedFromDataStore() {
        if (migratedLegacy) return
        val legacyJson = prefs.getCurrent().smsEditRulesJson
        if (legacyJson.isNotBlank() && legacyJson != "[]" && db.smsEditRuleDao().count() == 0) {
            val decoded = SmsEditRuleCodec.decode(legacyJson)
            if (decoded.isNotEmpty()) {
                db.smsEditRuleDao().upsertAll(decoded.map { it.toEntity() })
            }
        }
        migratedLegacy = true
    }

    suspend fun loadRules(): List<SmsEditRule> {
        ensureMigratedFromDataStore()
        val roomRules = db.smsEditRuleDao().getAll().map { it.toDomain() }
        return if (roomRules.isNotEmpty()) roomRules
        else SmsEditRuleCodec.decode(prefs.getCurrent().smsEditRulesJson)
    }

    suspend fun syncRulesSnapshotToPrefs(rules: List<SmsEditRule>) {
        // Keep DataStore mirror updated so existing reactive UI observers stay instant
        prefs.setSmsEditRulesJson(SmsEditRuleCodec.encode(rules.take(250)))
    }

    suspend fun findMatchingRule(
        sender: String,
        body: String,
        merchantRaw: String?,
        preloadedRules: List<SmsEditRule>? = null
    ): SmsEditRule? {
        val rules = preloadedRules ?: loadRules()
        return SmsEditRuleCodec.findBestMatch(rules, sender, body, merchantRaw)
    }

    suspend fun findLearnedAccountRule(
        sender: String,
        body: String,
        last4: String?,
        merchantRaw: String?,
        preloadedRules: List<SmsEditRule>? = null
    ): SmsEditRule? {
        val rules = preloadedRules ?: loadRules()
        return SmsEditRuleCodec.findLearnedAccountRule(rules, sender, body, last4, merchantRaw)
    }

    suspend fun updateRule(rule: SmsEditRule) {
        ensureMigratedFromDataStore()
        val updated = rule.copy(updatedAtMillis = System.currentTimeMillis())
        db.smsEditRuleDao().upsert(updated.toEntity())
        syncRulesSnapshotToPrefs(db.smsEditRuleDao().getAll().map { it.toDomain() })
    }

    /**
     * Inspects an approved Inbox SMS batch and remembers any edits made by the user
     * (type change, payee rename, category edit, account / to-account selection, person, or custom note).
     * Returns true if a rule was learned or updated.
     */
    suspend fun learnFromInboxConfirmation(
        inboxItem: InboxItemEntity,
        originalCommands: List<ProposedCommand>,
        confirmedCommands: List<ProposedCommand>,
        categories: List<CategoryEntity>,
        scope: RuleSaveScope = RuleSaveScope.ALWAYS_APPLY
    ): Boolean {
        if (scope == RuleSaveScope.JUST_THIS_ONCE) return false
        val meta = SmsInboxMetaCodec.extractFromCommandJson(inboxItem.parsedJson)
        if (inboxItem.smsId == null && meta == null) return false

        val confirmed = confirmedCommands.firstOrNull { it.type != CommandType.UNKNOWN } ?: return false
        if (confirmed.type !in SUPPORTED_LEARNING_TYPES) return false

        val original = originalCommands.firstOrNull { it.type != CommandType.UNKNOWN }
        val wasEdited = original == null ||
            original.type != confirmed.type ||
            !norm(original.payee).equals(norm(confirmed.payee), ignoreCase = true) ||
            !norm(original.categoryName).equals(norm(confirmed.categoryName), ignoreCase = true) ||
            original.categoryId != confirmed.categoryId ||
            original.accountId != confirmed.accountId ||
            original.toAccountId != confirmed.toAccountId ||
            !norm(original.personName).equals(norm(confirmed.personName), ignoreCase = true) ||
            noteWasUserCustomized(original.note, confirmed.note) ||
            meta?.isP2pCandidate == true ||
            meta?.isUnknownAccount == true

        if (!wasEdited) return false

        val rawSms = inboxItem.smsId?.let { db.smsRawDao().getById(it) }
        val sender = rawSms?.sender ?: meta?.sender.orEmpty()
        val body = rawSms?.body ?: inboxItem.rawText
        val resolvedCatName = confirmed.categoryName?.takeIf { it.isNotBlank() }
            ?: confirmed.categoryId?.let { cid -> categories.firstOrNull { it.id == cid }?.name }

        val customNote = if (noteWasUserCustomized(original?.note, confirmed.note)) {
            confirmed.note?.trim()?.takeIf { it.isNotBlank() }
        } else null

        saveRulesForSms(
            sender = sender,
            body = body,
            origMerchantRaw = meta?.merchantDisplay ?: original?.payee,
            sourceLast4 = meta?.accountLast4,
            targetType = confirmed.type,
            payee = confirmed.payee ?: confirmed.personName,
            categoryName = resolvedCatName,
            accountId = confirmed.accountId,
            accountName = confirmed.accountName,
            toAccountId = confirmed.toAccountId,
            toAccountName = confirmed.toAccountName,
            personName = confirmed.personName,
            customNote = customNote
        )
        return true
    }

    suspend fun learnFromManualTransactionSave(
        sender: String,
        body: String,
        meta: SmsInboxMeta?,
        tx: TransactionEntity,
        accountName: String?,
        toAccountName: String?,
        categoryName: String?
    ) {
        val cmdType = when (tx.type) {
            TransactionType.INCOME -> CommandType.INCOME
            TransactionType.TRANSFER -> CommandType.TRANSFER
            else -> CommandType.EXPENSE
        }
        val customNote = tx.note?.trim()?.takeIf {
            it.isNotBlank() && !it.startsWith("SMS ·", ignoreCase = true)
        }
        saveRulesForSms(
            sender = sender,
            body = body,
            origMerchantRaw = meta?.merchantDisplay ?: tx.payee,
            sourceLast4 = meta?.accountLast4,
            targetType = cmdType,
            payee = tx.payee,
            categoryName = categoryName,
            accountId = tx.accountId,
            accountName = accountName,
            toAccountId = tx.toAccountId,
            toAccountName = toAccountName,
            personName = null,
            customNote = customNote
        )
    }

    suspend fun learnFromManualLedgerSave(
        sender: String,
        body: String,
        meta: SmsInboxMeta?,
        entry: LedgerEntryEntity,
        personName: String,
        accountName: String?
    ) {
        val cmdType = when (entry.kind) {
            LedgerKind.BORROW -> CommandType.BORROW
            LedgerKind.REPAY_RECEIVED -> CommandType.REPAYMENT_RECEIVED
            LedgerKind.REPAY_PAID -> CommandType.REPAYMENT_PAID
            else -> CommandType.LEND
        }
        val customNote = entry.note?.trim()?.takeIf {
            it.isNotBlank() && !it.startsWith("SMS ·", ignoreCase = true)
        }
        saveRulesForSms(
            sender = sender,
            body = body,
            origMerchantRaw = meta?.merchantDisplay ?: personName,
            sourceLast4 = meta?.accountLast4,
            targetType = cmdType,
            payee = personName,
            categoryName = null,
            accountId = entry.accountId,
            accountName = accountName,
            toAccountId = null,
            toAccountName = null,
            personName = personName,
            customNote = customNote
        )
    }

    suspend fun deleteRuleById(ruleId: String) {
        ensureMigratedFromDataStore()
        db.smsEditRuleDao().deleteById(ruleId)
        syncRulesSnapshotToPrefs(db.smsEditRuleDao().getAll().map { it.toDomain() })
    }

    suspend fun deleteRulesBulk(ruleIds: Set<String>, merchantKeys: Set<String>) {
        if (ruleIds.isEmpty() && merchantKeys.isEmpty()) return
        ensureMigratedFromDataStore()
        for (k in merchantKeys) {
            db.merchantMemoryDao().deleteByKey(k)
        }
        val allRemovedIds = ruleIds + merchantKeys.map { "mer:$it" }
        db.smsEditRuleDao().deleteByIds(allRemovedIds)
        syncRulesSnapshotToPrefs(db.smsEditRuleDao().getAll().map { it.toDomain() })
    }

    suspend fun deleteRulesForMerchantKey(merchantKey: String) {
        db.merchantMemoryDao().deleteByKey(merchantKey)
        val ruleId = "mer:$merchantKey"
        deleteRuleById(ruleId)
    }

    /**
     * Remembers account mapping by BOTH:
     * 1. (sender + last4) when 4 digits exist, AND
     * 2. Normalized SMS message body signature — so the next time a message with the same body
     *    shape arrives, it is automatically assigned to the account the user created/selected!
     */
    suspend fun rememberAccountMapping(
        sender: String,
        last4: String?,
        body: String?,
        accountId: Long,
        accountName: String,
        cmdTypeHint: String = CommandType.EXPENSE
    ) {
        ensureMigratedFromDataStore()
        val cleanLast4 = SmsEditRuleCodec.normalizeLast4(last4)
        val senderCore = SmsMessageFilter.extractSenderCore(sender)
        val cleanBody = body?.trim().orEmpty()
        if (cleanLast4 == null && senderCore.isBlank() && cleanBody.isBlank()) return

        val now = System.currentTimeMillis()
        val snippet = cleanBody.replace('\n', ' ').take(72).takeIf { it.isNotBlank() }

        suspend fun upsertDb(rule: SmsEditRule) {
            val prev = db.smsEditRuleDao().getById(rule.id)
            val merged = if (prev != null) {
                rule.copy(
                    hitCount = prev.hitCount + 1,
                    sampleSnippet = rule.sampleSnippet ?: prev.sampleSnippet
                )
            } else rule
            db.smsEditRuleDao().upsert(merged.toEntity())
        }

        if (cleanLast4 != null) {
            val sig = SmsEditRuleCodec.buildAccountLast4Signature(sender, cleanLast4)
            upsertDb(
                SmsEditRule(
                    id = "acc:$sig",
                    kind = SmsEditRuleKind.ACCOUNT,
                    signature = sig,
                    targetCommandType = cmdTypeHint,
                    preferredAccountId = accountId,
                    preferredAccountName = accountName,
                    sourceAccountLast4 = cleanLast4,
                    sampleSnippet = snippet,
                    updatedAtMillis = now
                )
            )
        }
        if (cleanBody.isNotBlank()) {
            // Exact body-shape rule: guarantees messages with same body auto-assign to this account!
            val bodySig = SmsEditRuleCodec.buildMessageSignature(sender, cleanBody)
            upsertDb(
                SmsEditRule(
                    id = "accbody:$bodySig",
                    kind = SmsEditRuleKind.ACCOUNT,
                    signature = bodySig,
                    targetCommandType = cmdTypeHint,
                    preferredAccountId = accountId,
                    preferredAccountName = accountName,
                    sourceAccountLast4 = cleanLast4,
                    sampleSnippet = snippet,
                    updatedAtMillis = now
                )
            )
        } else if (cleanLast4 == null && senderCore.isNotBlank()) {
            val sig = SmsEditRuleCodec.buildAccountSenderSignature(sender)
            upsertDb(
                SmsEditRule(
                    id = "acc:$sig",
                    kind = SmsEditRuleKind.ACCOUNT,
                    signature = sig,
                    targetCommandType = cmdTypeHint,
                    preferredAccountId = accountId,
                    preferredAccountName = accountName,
                    sampleSnippet = snippet,
                    updatedAtMillis = now
                )
            )
        }

        syncRulesSnapshotToPrefs(db.smsEditRuleDao().getAll().map { it.toDomain() })
    }

    private suspend fun saveRulesForSms(
        sender: String,
        body: String,
        origMerchantRaw: String?,
        sourceLast4: String?,
        targetType: String,
        payee: String?,
        categoryName: String?,
        accountId: Long?,
        accountName: String?,
        toAccountId: Long?,
        toAccountName: String?,
        personName: String?,
        customNote: String?
    ) {
        val cleanPayee = payee?.trim()?.takeIf { it.isNotBlank() }
        val cleanPerson = personName?.trim()?.takeIf { it.isNotBlank() }
        val cleanCat = categoryName?.trim()?.takeIf { it.isNotBlank() }
        val now = System.currentTimeMillis()
        val snippet = body.trim().replace('\n', ' ').take(72)

        val currentRules = loadRules().toMutableList()

        fun upsertRule(rule: SmsEditRule) {
            val idx = currentRules.indexOfFirst { it.id == rule.id }
            if (idx >= 0) {
                val prev = currentRules[idx]
                currentRules[idx] = rule.copy(
                    hitCount = prev.hitCount + 1,
                    preferredNote = rule.preferredNote ?: prev.preferredNote,
                    preferredToAccountId = rule.preferredToAccountId ?: prev.preferredToAccountId,
                    preferredToAccountName = rule.preferredToAccountName ?: prev.preferredToAccountName
                )
            } else {
                currentRules.add(0, rule)
            }
        }

        val msgSig = SmsEditRuleCodec.buildMessageSignature(sender, body)
        upsertRule(
            SmsEditRule(
                id = "msg:$msgSig",
                kind = SmsEditRuleKind.MESSAGE,
                signature = msgSig,
                targetCommandType = targetType,
                preferredPayee = cleanPayee,
                preferredCategoryName = cleanCat,
                preferredAccountId = accountId,
                preferredAccountName = accountName,
                preferredToAccountId = toAccountId,
                preferredToAccountName = toAccountName,
                preferredPersonName = cleanPerson,
                preferredNote = customNote,
                sourceAccountLast4 = sourceLast4,
                sampleSnippet = snippet,
                updatedAtMillis = now
            )
        )

        val origKey = MerchantNormalizer.normalizeKey(origMerchantRaw)
        val finalKey = MerchantNormalizer.normalizeKey(cleanPayee ?: cleanPerson)
        val merchantKeys = listOf(origKey, finalKey).filter { it.isNotEmpty() }.distinct()
        for (mKey in merchantKeys) {
            upsertRule(
                SmsEditRule(
                    id = "mer:$mKey",
                    kind = SmsEditRuleKind.MERCHANT,
                    signature = mKey,
                    targetCommandType = targetType,
                    preferredPayee = cleanPayee,
                    preferredCategoryName = cleanCat,
                    preferredAccountId = accountId,
                    preferredAccountName = accountName,
                    preferredToAccountId = toAccountId,
                    preferredToAccountName = toAccountName,
                    preferredPersonName = cleanPerson,
                    preferredNote = customNote,
                    sourceAccountLast4 = sourceLast4,
                    sampleSnippet = snippet,
                    updatedAtMillis = now
                )
            )
        }

        if (accountId != null && !accountName.isNullOrBlank()) {
            val clean4 = SmsEditRuleCodec.normalizeLast4(sourceLast4)
            val senderCore = SmsMessageFilter.extractSenderCore(sender)
            if (clean4 != null) {
                val accSig = SmsEditRuleCodec.buildAccountLast4Signature(sender, clean4)
                upsertRule(
                    SmsEditRule(
                        id = "acc:$accSig",
                        kind = SmsEditRuleKind.ACCOUNT,
                        signature = accSig,
                        targetCommandType = targetType,
                        preferredAccountId = accountId,
                        preferredAccountName = accountName,
                        sourceAccountLast4 = clean4,
                        sampleSnippet = snippet,
                        updatedAtMillis = now
                    )
                )
            } else if (senderCore.isNotBlank()) {
                val accSig = SmsEditRuleCodec.buildAccountSenderSignature(sender)
                upsertRule(
                    SmsEditRule(
                        id = "acc:$accSig",
                        kind = SmsEditRuleKind.ACCOUNT,
                        signature = accSig,
                        targetCommandType = targetType,
                        preferredAccountId = accountId,
                        preferredAccountName = accountName,
                        sampleSnippet = snippet,
                        updatedAtMillis = now
                    )
                )
            }
        }

        // Persist all learned rules cleanly in Room (no 200-cap eviction!) and mirror snapshot to DataStore
        ensureMigratedFromDataStore()
        val toSave = currentRules.filter { it.updatedAtMillis == now }
        if (toSave.isNotEmpty()) {
            db.smsEditRuleDao().upsertAll(toSave.map { it.toEntity() })
        }
        syncRulesSnapshotToPrefs(db.smsEditRuleDao().getAll().map { it.toDomain() })

        // Mirror into Room merchant_memory ONLY for unambiguous types — NEVER map REPAYMENT_* as fresh LEND/BORROW!
        val memType = when (targetType) {
            CommandType.INCOME -> MerchantMemoryType.INCOME
            CommandType.TRANSFER -> MerchantMemoryType.TRANSFER
            CommandType.LEND -> MerchantMemoryType.LEDGER_LEND
            CommandType.BORROW -> MerchantMemoryType.LEDGER_BORROW
            CommandType.REPAYMENT_PAID, CommandType.REPAYMENT_RECEIVED -> null
            else -> MerchantMemoryType.EXPENSE
        }
        if (memType != null) {
            val memCategory = when (targetType) {
                CommandType.TRANSFER -> "Transfer"
                CommandType.LEND, CommandType.BORROW -> "People Ledger"
                else -> cleanCat.orEmpty()
            }
            val displayLabel = cleanPayee ?: cleanPerson ?: origMerchantRaw?.trim().orEmpty()
            if (origKey.isNotEmpty() && displayLabel.isNotBlank()) {
                db.merchantMemoryDao().upsert(
                    com.example.data.local.MerchantMemoryEntity(
                        merchantKey = origKey,
                        displayName = displayLabel,
                        category = memCategory,
                        type = memType,
                        preferredAccountId = accountId,
                        source = "USER",
                        updatedAt = now
                    )
                )
            }
            if (finalKey.isNotEmpty() && finalKey != origKey && displayLabel.isNotBlank()) {
                db.merchantMemoryDao().upsert(
                    com.example.data.local.MerchantMemoryEntity(
                        merchantKey = finalKey,
                        displayName = displayLabel,
                        category = memCategory,
                        type = memType,
                        preferredAccountId = accountId,
                        source = "USER",
                        updatedAt = now
                    )
                )
            }
        }
    }

    private fun noteWasUserCustomized(origNote: String?, newNote: String?): Boolean {
        val o = origNote?.trim().orEmpty()
        val n = newNote?.trim().orEmpty()
        if (o == n) return false
        if (n.isEmpty() || n.startsWith("SMS ·", ignoreCase = true)) return false
        return true
    }

    private fun norm(s: String?): String = s?.trim().orEmpty()

    companion object {
        private val SUPPORTED_LEARNING_TYPES = setOf(
            CommandType.EXPENSE,
            CommandType.INCOME,
            CommandType.TRANSFER,
            CommandType.LEND,
            CommandType.BORROW,
            CommandType.REPAYMENT_RECEIVED,
            CommandType.REPAYMENT_PAID
        )
    }
}
