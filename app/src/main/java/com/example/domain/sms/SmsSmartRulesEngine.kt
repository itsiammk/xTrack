package com.example.domain.sms

import com.example.data.local.AccountEntity
import com.example.data.local.AccountType
import com.example.data.local.SmsPaymentMode
import com.example.data.local.TransactionEntity
import com.example.data.local.TransactionSource
import com.example.data.local.TransactionType
import com.example.domain.util.MoneyUtils
import kotlin.math.abs

data class AccountMappingResult(
    val account: AccountEntity?,
    val explicitlyMappedByLast4OrBank: Boolean,
    val isUnknownLast4: Boolean,
    val suggestedAccountLabel: String?
)

data class SpecialTransferMatch(
    val fromAccount: AccountEntity?,
    val toAccount: AccountEntity?,
    val note: String
)

data class RefundMatchResult(
    val originalTx: TransactionEntity,
    val updatedOriginalTx: TransactionEntity?, // null when full refund deletes original expense
    val isFullRefund: Boolean
)

/**
 * Pure-Kotlin Stage 3 Smart Rules engine:
 * - Account last-4 mapping & strict unknown-account detection (never guesses when last4 is unknown)
 * - Deduplication using transaction date/time & matching direction
 * - ATM withdrawals, credit card bill payments & context-safe internal self-transfers
 * - Refund / reversal matching with high-precision scoring
 * - Bank Avl Bal reconciliation diff & duplicate-charge / unusual-spend anomaly alerts
 */
object SmsSmartRulesEngine {

    private const val DEDUP_WINDOW_MILLIS = 300_000L // ±5 minutes
    private const val CROSS_CHANNEL_WINDOW_MILLIS = 180_000L // ±3 minutes

    fun mapAccount(
        accounts: List<AccountEntity>,
        parsed: ParsedSmsData
    ): AccountMappingResult {
        val active = accounts.filter { !it.archived }
        val last4 = parsed.accountLast4?.takeIf { it.length == 4 }
        val bankHint = parsed.bankHint?.lowercase().orEmpty()

        if (last4 != null) {
            // Prefer exact bank + last4 when multiple banks share the same 4 digits
            val matchingLast4 = active.filter { it.last4 == last4 || it.name.contains(last4) }
            if (matchingLast4.size == 1) {
                return AccountMappingResult(
                    account = matchingLast4.first(),
                    explicitlyMappedByLast4OrBank = true,
                    isUnknownLast4 = false,
                    suggestedAccountLabel = null
                )
            } else if (matchingLast4.size > 1) {
                val bankMatched = if (bankHint.isNotBlank()) {
                    matchingLast4.firstOrNull { acc ->
                        acc.name.lowercase().contains(bankHint) || bankHint.contains(acc.name.lowercase())
                    }
                } else null
                if (bankMatched != null) {
                    return AccountMappingResult(
                        account = bankMatched,
                        explicitlyMappedByLast4OrBank = true,
                        isUnknownLast4 = false,
                        suggestedAccountLabel = null
                    )
                }
                // Ambiguous last4 across multiple accounts: ask user instead of guessing
                val labelPrefix = parsed.bankHint ?: if (parsed.mode == SmsPaymentMode.CARD) "Card" else "Bank"
                return AccountMappingResult(
                    account = null,
                    explicitlyMappedByLast4OrBank = false,
                    isUnknownLast4 = true,
                    suggestedAccountLabel = "$labelPrefix ••$last4"
                )
            }

            // Unknown 4 digits: NEVER silently pre-select a guessed account
            val labelPrefix = parsed.bankHint ?: if (parsed.mode == SmsPaymentMode.CARD) "Card" else "Bank"
            return AccountMappingResult(
                account = null,
                explicitlyMappedByLast4OrBank = false,
                isUnknownLast4 = true,
                suggestedAccountLabel = "$labelPrefix ••$last4"
            )
        }

        if (bankHint.isNotBlank()) {
            val byBank = active.filter { acc ->
                acc.name.lowercase().contains(bankHint) ||
                    bankHint.contains(acc.name.lowercase())
            }
            if (byBank.size == 1) {
                return AccountMappingResult(
                    account = byBank.first(),
                    explicitlyMappedByLast4OrBank = true,
                    isUnknownLast4 = false,
                    suggestedAccountLabel = null
                )
            }
        }

        val fallback = when (parsed.mode) {
            SmsPaymentMode.UPI -> active.firstOrNull { it.type == AccountType.UPI }
                ?: active.firstOrNull { it.type == AccountType.BANK }
            SmsPaymentMode.CARD -> active.firstOrNull { it.type == AccountType.CREDIT_CARD }
                ?: active.firstOrNull { it.type == AccountType.BANK }
            SmsPaymentMode.ATM -> active.firstOrNull { it.type == AccountType.BANK }
            else -> active.firstOrNull { it.type == AccountType.BANK }
                ?: active.firstOrNull { it.type == AccountType.UPI }
        } ?: active.firstOrNull()

        return AccountMappingResult(
            account = fallback,
            explicitlyMappedByLast4OrBank = false,
            isUnknownLast4 = false,
            suggestedAccountLabel = null
        )
    }

    private fun txDirectionMatches(tx: TransactionEntity, smsDirection: String): Boolean =
        when (tx.type) {
            TransactionType.EXPENSE -> smsDirection == SmsDirection.DEBIT
            TransactionType.INCOME -> smsDirection == SmsDirection.CREDIT
            TransactionType.TRANSFER -> true
            else -> true
        }

    /**
     * Checks whether [parsed] is a duplicate of an existing transaction:
     * 1. Exact UPI Ref match (same direction so reversal isn't dropped!)
     * 2. Same amount + same direction + same account (or cross-channel merchant match) within ±5 min window
     */
    fun findDuplicateTransaction(
        existingTransactions: List<TransactionEntity>,
        parsed: ParsedSmsData,
        resolvedAccountId: Long?
    ): TransactionEntity? {
        val ref = parsed.upiRef?.trim()?.takeIf { it.isNotBlank() }
        if (ref != null) {
            existingTransactions.firstOrNull { tx ->
                !tx.upiRef.isNullOrBlank() &&
                    tx.upiRef.equals(ref, ignoreCase = true) &&
                    txDirectionMatches(tx, parsed.direction)
            }?.let { return it }
        }

        return existingTransactions.firstOrNull { tx ->
            if (tx.amountPaise != parsed.amountPaise) return@firstOrNull false
            if (!txDirectionMatches(tx, parsed.direction)) return@firstOrNull false

            // Compare actual transaction epoch day first so historical scans & delayed SMS dedup accurately
            val dayDiff = abs(tx.dateEpochDay - parsed.dateEpochDay)
            if (dayDiff > 1L) return@firstOrNull false

            val timeDiff = abs(tx.createdAt - parsed.timestampMillis)
            val sameDayWindowOk = timeDiff <= DEDUP_WINDOW_MILLIS ||
                (dayDiff == 0L && tx.source == TransactionSource.SMS && ref != null && ref == tx.upiRef)
            if (!sameDayWindowOk) return@firstOrNull false

            val sameAccount = resolvedAccountId != null && tx.accountId == resolvedAccountId
            val merchSim = MerchantNormalizer.tokenSimilarity(tx.payee, parsed.merchantRaw)
            val merchantMatches = merchSim >= 0.65 ||
                (parsed.merchantRaw.isNullOrBlank() && tx.payee.isNullOrBlank())

            when {
                sameAccount && merchantMatches -> true
                sameAccount && tx.source == TransactionSource.SMS && timeDiff <= 120_000L -> true
                // Cross-channel (Bank SMS + UPI app notification) within ±3 min for same amount, direction, and merchant
                merchSim >= 0.85 && timeDiff <= CROSS_CHANNEL_WINDOW_MILLIS && tx.type != TransactionType.TRANSFER -> true
                else -> false
            }
        }
    }

    /**
     * Checks whether a pending Inbox SMS draft already represents the same payment
     * (by UPI ref or by amount + direction + account/merchant + ±5m window).
     */
    fun isDuplicatePendingInbox(
        pendingMetas: List<Triple<Long, Long, SmsInboxMeta>>, // (inboxId, createdAt, meta)
        parsed: ParsedSmsData,
        amountPaiseByInboxId: Map<Long, Long>
    ): Long? {
        val ref = parsed.upiRef?.trim()?.takeIf { it.isNotBlank() }
        for ((inboxId, createdAt, meta) in pendingMetas) {
            if (ref != null && !meta.upiRef.isNullOrBlank() &&
                meta.upiRef.equals(ref, ignoreCase = true) &&
                (meta.direction == null || meta.direction == parsed.direction)
            ) {
                return inboxId
            }
            val existingAmt = amountPaiseByInboxId[inboxId] ?: continue
            if (existingAmt != parsed.amountPaise) continue
            if (meta.direction != null && meta.direction != parsed.direction) continue
            val timeDiff = abs(createdAt - parsed.timestampMillis)
            if (timeDiff > DEDUP_WINDOW_MILLIS) continue

            val merchSim = MerchantNormalizer.tokenSimilarity(meta.merchantDisplay, parsed.merchantRaw)
            val sameLast4 = !parsed.accountLast4.isNullOrBlank() && meta.accountLast4 == parsed.accountLast4
            if ((sameLast4 && merchSim >= 0.65) || (merchSim >= 0.85 && timeDiff <= CROSS_CHANNEL_WINDOW_MILLIS)) {
                return inboxId
            }
        }
        return null
    }

    fun mergeDuplicateInfo(
        existing: TransactionEntity,
        parsed: ParsedSmsData,
        displayMerchant: String?
    ): TransactionEntity? {
        var updated = existing
        var changed = false
        if (updated.upiRef.isNullOrBlank() && !parsed.upiRef.isNullOrBlank()) {
            updated = updated.copy(upiRef = parsed.upiRef)
            changed = true
        }
        if (updated.payee.isNullOrBlank() && !displayMerchant.isNullOrBlank()) {
            updated = updated.copy(payee = displayMerchant)
            changed = true
        }
        if (updated.smsId == null && existing.source != TransactionSource.SMS) {
            if (updated.note.isNullOrBlank() && !parsed.upiRef.isNullOrBlank()) {
                updated = updated.copy(note = "Ref ${parsed.upiRef}")
                changed = true
            }
        }
        return if (changed) updated else null
    }

    /** Context-aware account last-4 matcher preventing false hits against years ("2026") or round amounts ("5000"). */
    internal fun mentionsAccountLast4InContext(body: String, last4: String): Boolean {
        if (last4.length != 4) return false
        val escaped = Regex.escape(last4)
        val ctxRegex = Regex(
            "(?:(?:a/c|acct|account|card)\\s*(?:no\\.?|ending(?:\\s+with)?)?\\s*[Xx*]*$escaped\\b|[Xx*]{2,}$escaped\\b)",
            RegexOption.IGNORE_CASE
        )
        return ctxRegex.containsMatchIn(body)
    }

    /**
     * Detects ATM withdrawals, Credit Card bill payments, and internal self-transfers
     * between the user's own accounts/cards.
     */
    fun resolveSpecialTransfer(
        accounts: List<AccountEntity>,
        parsed: ParsedSmsData,
        primaryAccount: AccountEntity?,
        body: String
    ): SpecialTransferMatch? {
        val active = accounts.filter { !it.archived }
        val lowerBody = body.lowercase()
        val lowerMerchant = parsed.merchantRaw?.lowercase().orEmpty()

        // 1. ATM Cash Withdrawal -> Transfer from Bank to Cash
        if (parsed.isAtmWithdrawal) {
            val fromBank = primaryAccount?.takeIf { it.type != AccountType.CASH }
                ?: active.firstOrNull { it.type == AccountType.BANK }
            val toCash = active.firstOrNull { it.type == AccountType.CASH }
            return SpecialTransferMatch(
                fromAccount = fromBank,
                toAccount = toCash,
                note = "ATM cash withdrawal"
            )
        }

        // 2. Credit Card Bill Payment -> Transfer from Bank/UPI to Credit Card
        val ccBillMention = parsed.isCreditCardBillHint ||
            "credit card bill" in lowerMerchant ||
            "cc bill" in lowerMerchant ||
            ("cred" in lowerMerchant && "card" in lowerBody)
        if (ccBillMention) {
            val cards = active.filter { it.type == AccountType.CREDIT_CARD }
            val bankSource = primaryAccount?.takeIf { it.type != AccountType.CREDIT_CARD }
                ?: active.firstOrNull { it.type == AccountType.BANK }
                ?: active.firstOrNull { it.type == AccountType.UPI }
            // Match card mentioned explicitly in body context (NOT the paying bank's last4!)
            val ccTarget = cards.firstOrNull { card ->
                val l4 = card.last4
                !l4.isNullOrBlank() && l4 != bankSource?.last4 && mentionsAccountLast4InContext(body, l4)
            } ?: cards.firstOrNull { card ->
                card.name.length >= 4 && card.name.lowercase() in lowerBody
            } ?: if (cards.size == 1) cards.first() else null

            if (ccTarget != null && bankSource != null && ccTarget.id != bankSource.id) {
                return SpecialTransferMatch(
                    fromAccount = bankSource,
                    toAccount = ccTarget,
                    note = "Credit card bill payment"
                )
            }
            if (bankSource != null && cards.size > 1) {
                // Leave destination unselected so user explicitly chooses which credit card was paid
                return SpecialTransferMatch(
                    fromAccount = bankSource,
                    toAccount = null,
                    note = "Credit card bill payment (pick card)"
                )
            }
        }

        // 3. Internal transfer between own accounts (strict contextual last4 match only)
        val otherAccountHint = active.firstOrNull { acc ->
            acc.id != primaryAccount?.id && (
                (!acc.last4.isNullOrBlank() && mentionsAccountLast4InContext(body, acc.last4)) ||
                    (acc.name.length >= 5 && acc.name.lowercase() in lowerMerchant)
                )
        }
        if (parsed.isSelfTransferHint || otherAccountHint != null) {
            val (fromAcc, toAcc) = if (parsed.direction == SmsDirection.CREDIT) {
                otherAccountHint to primaryAccount
            } else {
                primaryAccount to otherAccountHint
            }
            if (fromAcc != null && toAcc != null && fromAcc.id != toAcc.id) {
                return SpecialTransferMatch(
                    fromAccount = fromAcc,
                    toAccount = toAcc,
                    note = "Internal transfer (${fromAcc.name} → ${toAcc.name})"
                )
            }
            if (parsed.isSelfTransferHint) {
                return SpecialTransferMatch(
                    fromAccount = primaryAccount,
                    toAccount = null,
                    note = "Internal transfer"
                )
            }
        }

        return null
    }

    /**
     * Matches an incoming refund/reversal credit SMS against recent expense transactions (within 30 days)
     * with precision scoring: requires either exact UPI ref OR merchant similarity (never amount+account alone).
     */
    fun matchRefundToOriginalDebit(
        recentExpenses: List<TransactionEntity>,
        refundSms: ParsedSmsData,
        resolvedAccountId: Long?
    ): RefundMatchResult? {
        if (refundSms.direction != SmsDirection.CREDIT || !refundSms.isRefundOrReversal) return null
        val minDay = refundSms.dateEpochDay - 30L

        var bestTx: TransactionEntity? = null
        var bestScore = 0

        for (tx in recentExpenses) {
            if (tx.type != TransactionType.EXPENSE) continue
            if (tx.dateEpochDay < minDay || tx.dateEpochDay > refundSms.dateEpochDay + 1L) continue
            if (tx.amountPaise < refundSms.amountPaise) continue

            val exactRef = !refundSms.upiRef.isNullOrBlank() && !tx.upiRef.isNullOrBlank() &&
                refundSms.upiRef.equals(tx.upiRef, ignoreCase = true)
            val sim = MerchantNormalizer.tokenSimilarity(tx.payee, refundSms.merchantRaw)
            val sameAmt = tx.amountPaise == refundSms.amountPaise
            val sameAcc = resolvedAccountId != null && tx.accountId == resolvedAccountId

            // Guardrail: never match unrelated expenses just because amount & account happened to match
            if (!exactRef && sim < 0.5) continue

            var score = 0
            if (exactRef) score += 100
            if (sameAmt) score += 40
            if (sim >= 0.5) score += 50
            if (sameAcc) score += 20

            if (score > bestScore) {
                bestScore = score
                bestTx = tx
            }
        }

        val match = bestTx?.takeIf { bestScore >= 70 } ?: return null
        val isFull = refundSms.amountPaise >= match.amountPaise
        val updated = if (isFull) {
            null
        } else {
            val remaining = match.amountPaise - refundSms.amountPaise
            val refundLabel = "Refund netted (${MoneyUtils.formatInr(refundSms.amountPaise)})"
            val newNote = listOfNotNull(match.note?.takeIf { it.isNotBlank() }, refundLabel).joinToString(" · ")
            match.copy(
                amountPaise = remaining,
                note = newNote
            )
        }
        return RefundMatchResult(
            originalTx = match,
            updatedOriginalTx = updated,
            isFullRefund = isFull
        )
    }

    /**
     * Compares a bank SMS's reported Avl Bal with xTrack's computed account balance
     * (after accounting for the incoming transaction). Returns the difference in paise
     * (bankBalance - expectedXTrackBalance) only when it is meaningfully off (> ₹10).
     */
    fun checkBalanceDiscrepancy(
        bankAvailableBalancePaise: Long?,
        currentXTrackBalancePaise: Long,
        incomingAmountPaise: Long,
        direction: String,
        accountType: String
    ): Long? {
        if (bankAvailableBalancePaise == null) return null
        if (accountType == AccountType.CREDIT_CARD) return null
        val projectedBalance = if (direction == SmsDirection.CREDIT) {
            currentXTrackBalancePaise + incomingAmountPaise
        } else {
            currentXTrackBalancePaise - incomingAmountPaise
        }
        val diff = bankAvailableBalancePaise - projectedBalance
        return if (abs(diff) >= 1_000L) diff else null // ignore tiny rounding/paisa diffs <= ₹10
    }

    /**
     * Detects potential duplicate charges (same merchant + amount within 10 mins)
     * or unusually large first-time debits (>= ₹10,000) to warn the user immediately.
     */
    fun detectSpendAnomaly(
        parsed: ParsedSmsData,
        recentTransactions: List<TransactionEntity>,
        merchantKey: String
    ): String? {
        if (parsed.direction != SmsDirection.DEBIT) return null
        val tenMinAgo = parsed.timestampMillis - 600_000L
        val doubleCharge = recentTransactions.firstOrNull { tx ->
            tx.type == TransactionType.EXPENSE &&
                tx.amountPaise == parsed.amountPaise &&
                tx.dateEpochDay == parsed.dateEpochDay &&
                tx.createdAt >= tenMinAgo &&
                merchantKey.isNotEmpty() &&
                MerchantNormalizer.normalizeKey(tx.payee) == merchantKey &&
                (parsed.upiRef.isNullOrBlank() || tx.upiRef != parsed.upiRef)
        }
        if (doubleCharge != null) {
            return "Possible double charge! Paid ${MoneyUtils.formatInr(parsed.amountPaise)} again within 10 min"
        }
        if (parsed.amountPaise >= 1_000_000L && merchantKey.isNotEmpty()) { // >= ₹10,000
            val seenBefore = recentTransactions.any {
                MerchantNormalizer.normalizeKey(it.payee) == merchantKey
            }
            if (!seenBefore) {
                return "First-time large debit (${MoneyUtils.formatInr(parsed.amountPaise)}) at this payee"
            }
        }
        return null
    }
}
