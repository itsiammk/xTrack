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
 * - Account last-4 mapping & unknown-account detection
 * - Deduplication (upiRef first, then amount + account + ±5 min window + merchant)
 * - ATM withdrawals, credit card bill payments & internal self-transfers
 * - Refund / reversal matching & netting off original expense
 */
object SmsSmartRulesEngine {

    private const val DEDUP_WINDOW_MILLIS = 300_000L // ±5 minutes

    fun mapAccount(
        accounts: List<AccountEntity>,
        parsed: ParsedSmsData
    ): AccountMappingResult {
        val active = accounts.filter { !it.archived }
        val last4 = parsed.accountLast4?.takeIf { it.length == 4 }

        if (last4 != null) {
            active.firstOrNull { it.last4 == last4 }?.let { acc ->
                return AccountMappingResult(
                    account = acc,
                    explicitlyMappedByLast4OrBank = true,
                    isUnknownLast4 = false,
                    suggestedAccountLabel = null
                )
            }
            active.firstOrNull { acc -> acc.name.contains(last4) }?.let { acc ->
                return AccountMappingResult(
                    account = acc,
                    explicitlyMappedByLast4OrBank = true,
                    isUnknownLast4 = false,
                    suggestedAccountLabel = null
                )
            }
            // Unknown 4 digits: suggest linking/creating in Inbox rather than silently guessing
            val labelPrefix = parsed.bankHint ?: if (parsed.mode == SmsPaymentMode.CARD) "Card" else "Bank"
            return AccountMappingResult(
                account = active.firstOrNull {
                    if (parsed.mode == SmsPaymentMode.CARD) it.type == AccountType.CREDIT_CARD
                    else it.type == AccountType.BANK || it.type == AccountType.UPI
                } ?: active.firstOrNull(),
                explicitlyMappedByLast4OrBank = false,
                isUnknownLast4 = true,
                suggestedAccountLabel = "$labelPrefix ••$last4"
            )
        }

        val bankHint = parsed.bankHint?.lowercase().orEmpty()
        if (bankHint.isNotBlank()) {
            active.firstOrNull { acc ->
                acc.name.lowercase().contains(bankHint) ||
                    bankHint.contains(acc.name.lowercase())
            }?.let { acc ->
                return AccountMappingResult(
                    account = acc,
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

    /**
     * Checks whether [parsed] is a duplicate of an existing transaction:
     * 1. Exact UPI Ref match
     * 2. Same amount + same account (or strong merchant/SMS match) within ±5 minutes
     */
    fun findDuplicateTransaction(
        existingTransactions: List<TransactionEntity>,
        parsed: ParsedSmsData,
        resolvedAccountId: Long?
    ): TransactionEntity? {
        val ref = parsed.upiRef?.trim()?.takeIf { it.isNotBlank() }
        if (ref != null) {
            existingTransactions.firstOrNull { tx ->
                !tx.upiRef.isNullOrBlank() && tx.upiRef.equals(ref, ignoreCase = true)
            }?.let { return it }
        }

        return existingTransactions.firstOrNull { tx ->
            if (tx.amountPaise != parsed.amountPaise) return@firstOrNull false
            val timeDiff = abs(tx.createdAt - parsed.timestampMillis)
            if (timeDiff > DEDUP_WINDOW_MILLIS) return@firstOrNull false

            val sameAccount = resolvedAccountId != null && tx.accountId == resolvedAccountId
            val merchSim = MerchantNormalizer.tokenSimilarity(tx.payee, parsed.merchantRaw)
            val merchantMatches = merchSim >= 0.6 ||
                (parsed.merchantRaw.isNullOrBlank() && tx.payee.isNullOrBlank())

            when {
                sameAccount && merchantMatches -> true
                sameAccount && tx.source == TransactionSource.SMS && timeDiff <= 120_000L -> true
                // Dual Bank + UPI-App alert arriving within 2 mins for exact same merchant & amount
                merchSim >= 0.85 && timeDiff <= 120_000L && tx.type != TransactionType.TRANSFER -> true
                else -> false
            }
        }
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
            // Preserve original Manual tag, optionally enrich missing note
            if (updated.note.isNullOrBlank() && !parsed.upiRef.isNullOrBlank()) {
                updated = updated.copy(note = "Ref ${parsed.upiRef}")
                changed = true
            }
        }
        return if (changed) updated else null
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
            val ccTarget = active.firstOrNull {
                it.type == AccountType.CREDIT_CARD &&
                    (!parsed.accountLast4.isNullOrBlank() && it.last4 == parsed.accountLast4)
            } ?: active.firstOrNull { it.type == AccountType.CREDIT_CARD }
            val bankSource = primaryAccount?.takeIf { it.type != AccountType.CREDIT_CARD }
                ?: active.firstOrNull { it.type == AccountType.BANK }
                ?: active.firstOrNull { it.type == AccountType.UPI }
            if (ccTarget != null && bankSource != null && ccTarget.id != bankSource.id) {
                return SpecialTransferMatch(
                    fromAccount = bankSource,
                    toAccount = ccTarget,
                    note = "Credit card bill payment"
                )
            }
        }

        // 3. Internal transfer between own accounts (e.g. "self transfer" or merchant mentions another own last4)
        val otherAccountHint = active.firstOrNull { acc ->
            acc.id != primaryAccount?.id && (
                (!acc.last4.isNullOrBlank() && (acc.last4 in body || acc.last4 in lowerMerchant)) ||
                    (acc.name.length >= 4 && acc.name.lowercase() in lowerMerchant)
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
     * and nets off full or partial refunds cleanly.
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

            var score = 0
            if (!refundSms.upiRef.isNullOrBlank() && !tx.upiRef.isNullOrBlank() &&
                refundSms.upiRef.equals(tx.upiRef, ignoreCase = true)
            ) {
                score += 100
            }
            if (tx.amountPaise == refundSms.amountPaise) {
                score += 40
            }
            val sim = MerchantNormalizer.tokenSimilarity(tx.payee, refundSms.merchantRaw)
            if (sim >= 0.5) {
                score += 50
            }
            if (resolvedAccountId != null && tx.accountId == resolvedAccountId) {
                score += 20
            }

            if (score > bestScore) {
                bestScore = score
                bestTx = tx
            }
        }

        // Require strong confidence (e.g. merchant+amount or exact amount+same account or exact ref)
        val match = bestTx?.takeIf { bestScore >= 60 } ?: return null
        val isFull = refundSms.amountPaise >= match.amountPaise
        val updated = if (isFull) {
            null
        } else {
            val remaining = match.amountPaise - refundSms.amountPaise
            val refundLabel = "Refund netted (-${MoneyUtils.formatInr(refundSms.amountPaise)})"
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
}
