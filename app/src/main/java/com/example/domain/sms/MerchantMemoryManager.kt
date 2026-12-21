package com.example.domain.sms

import com.example.data.local.AccountEntity
import com.example.data.local.CategoryEntity
import com.example.data.local.CategoryKind
import com.example.data.local.LedgerEntryEntity
import com.example.data.local.LedgerKind
import com.example.data.local.MerchantMemoryEntity
import com.example.data.local.MerchantMemoryType
import com.example.data.local.PersonEntity
import com.example.data.local.SmsProcessStatus
import com.example.data.local.TransactionEntity
import com.example.data.local.TransactionType
import com.example.data.local.XTrackDatabase
import com.example.domain.util.DateUtils
import androidx.room.withTransaction

/**
 * Manages normalized [MerchantMemoryEntity] rules:
 * - Lookup known merchant category/type
 * - Learn when user edits a category & offer "apply to X past similar entries"
 * - Remember P2P UPI choice ("Expense" vs "Ledger" lend/borrow)
 */
class MerchantMemoryManager(private val db: XTrackDatabase) {

    suspend fun lookup(rawMerchant: String?): MerchantMemoryEntity? {
        val key = MerchantNormalizer.normalizeKey(rawMerchant)
        if (key.isEmpty()) return null
        db.merchantMemoryDao().getByKey(key)?.let { return it }
        // Fuzzy token overlap check for slight bank formatting differences
        val all = db.merchantMemoryDao().getAll()
        return all.firstOrNull { entry ->
            MerchantNormalizer.tokenSimilarity(entry.merchantKey, key) >= 0.85
        }
    }

    suspend fun rememberCategory(
        rawMerchant: String?,
        categoryName: String,
        txType: String
    ) {
        val key = MerchantNormalizer.normalizeKey(rawMerchant)
        if (key.isEmpty() || categoryName.isBlank()) return
        val memType = when (txType) {
            TransactionType.INCOME -> MerchantMemoryType.INCOME
            TransactionType.TRANSFER -> MerchantMemoryType.TRANSFER
            else -> MerchantMemoryType.EXPENSE
        }
        val display = MerchantNormalizer.toDisplayName(rawMerchant) ?: rawMerchant!!.trim()
        db.merchantMemoryDao().upsert(
            MerchantMemoryEntity(
                merchantKey = key,
                displayName = display,
                category = categoryName.trim(),
                type = memType
            )
        )
    }

    suspend fun findPastSimilarIds(
        rawMerchant: String?,
        targetCategoryId: Long?,
        excludeTxId: Long? = null
    ): List<Long> {
        val key = MerchantNormalizer.normalizeKey(rawMerchant)
        if (key.isEmpty() || targetCategoryId == null) return emptyList()
        val minDay = DateUtils.todayEpochDay() - 365L
        return db.transactionDao().findRecentExpensesForRefundMatch(minDay)
            .filter { tx ->
                tx.id != excludeTxId &&
                    tx.type != TransactionType.TRANSFER &&
                    tx.categoryId != targetCategoryId &&
                    MerchantNormalizer.normalizeKey(tx.payee) == key
            }
            .map { it.id }
    }

    suspend fun applyCategoryToPastTransactions(
        txIds: List<Long>,
        categoryId: Long
    ): Int {
        if (txIds.isEmpty()) return 0
        var updated = 0
        db.withTransaction {
            for (id in txIds) {
                val tx = db.transactionDao().getById(id) ?: continue
                if (tx.categoryId != categoryId && tx.type != TransactionType.TRANSFER) {
                    db.transactionDao().update(tx.copy(categoryId = categoryId))
                    updated++
                }
            }
        }
        return updated
    }

    suspend fun rememberP2pChoice(
        rawMerchant: String?,
        choiceType: String,
        fallbackCategoryName: String = "Other",
        personId: Long? = null
    ) {
        val key = MerchantNormalizer.normalizeKey(rawMerchant)
        if (key.isEmpty()) return
        val display = MerchantNormalizer.toDisplayName(rawMerchant) ?: rawMerchant!!.trim()
        db.merchantMemoryDao().upsert(
            MerchantMemoryEntity(
                merchantKey = key,
                displayName = display,
                category = fallbackCategoryName,
                type = choiceType,
                personId = personId,
                updatedAt = System.currentTimeMillis()
            )
        )
    }

    suspend fun resolveOrCreatePerson(displayName: String, rawHandle: String? = null): PersonEntity {
        val clean = displayName.trim()
        val cleanHandle = rawHandle?.trim()?.takeIf { it.isNotBlank() }
        val all = db.personDao().getAll()
        // 1. Prefer exact VPA/handle alias match first (avoids merging two different "Rahul"s)
        if (cleanHandle != null && ('@' in cleanHandle || cleanHandle.count { it.isDigit() } >= 8)) {
            all.firstOrNull { p ->
                p.aliases.split(',').any { it.trim().equals(cleanHandle, ignoreCase = true) }
            }?.let { return it }
        }
        // 2. Match exact name only if single-token name isn't colliding with a different VPA handle
        val nameMatches = all.filter { p ->
            p.name.equals(clean, ignoreCase = true) ||
                p.aliases.split(',').any { it.trim().equals(clean, ignoreCase = true) }
        }
        val safeExisting = nameMatches.firstOrNull { p ->
            if (cleanHandle == null || '@' !in cleanHandle) true
            else {
                val existingVpas = p.aliases.split(',').map { it.trim() }.filter { '@' in it }
                existingVpas.isEmpty() || existingVpas.any { it.equals(cleanHandle, ignoreCase = true) }
            }
        }
        if (safeExisting != null) {
            if (cleanHandle != null && '@' in cleanHandle &&
                safeExisting.aliases.split(',').none { it.trim().equals(cleanHandle, ignoreCase = true) }
            ) {
                val updatedAliases = listOfNotNull(safeExisting.aliases.takeIf { it.isNotBlank() }, cleanHandle).joinToString(",")
                val updated = safeExisting.copy(aliases = updatedAliases)
                db.personDao().update(updated)
                return updated
            }
            return safeExisting
        }
        val finalName = if (nameMatches.isNotEmpty() && cleanHandle != null && '@' in cleanHandle) {
            "$clean (${cleanHandle.substringBefore('@').take(12)})"
        } else clean
        val initialAliases = if (cleanHandle != null && !cleanHandle.equals(finalName, ignoreCase = true)) cleanHandle else ""
        val id = db.personDao().insert(PersonEntity(name = finalName, aliases = initialAliases))
        return PersonEntity(id = id, name = finalName, aliases = initialAliases)
    }

    /**
     * Converts a pending P2P SMS inbox item into a Ledger entry (Lend/Borrow)
     * and saves the user's choice into merchant_memory. Never guesses an account when unknown.
     */
    suspend fun resolveP2pInboxAsLedger(
        inboxId: Long,
        kind: String, // LedgerKind.LEND or LedgerKind.BORROW
        accounts: List<AccountEntity>
    ): Long? {
        val item = db.inboxDao().getById(inboxId) ?: return null
        val meta = SmsInboxMetaCodec.extractFromCommandJson(item.parsedJson) ?: return null
        val cmds = item.parsedJson?.let { com.example.ai.CommandJsonCodec.decodeStrict(it) }.orEmpty()
        val cmd = cmds.firstOrNull() ?: return null
        val amt = cmd.amountPaise ?: return null
        if (amt <= 0L) return null

        val rawPerson = meta.merchantDisplay ?: cmd.payee ?: return null
        val displayPerson = MerchantNormalizer.toDisplayName(rawPerson) ?: rawPerson
        val memType = if (kind == LedgerKind.BORROW) MerchantMemoryType.LEDGER_BORROW else MerchantMemoryType.LEDGER_LEND

        // Strict account resolution: do NOT silently guess when flagged unknown or ambiguous
        val accountId = cmd.accountId
            ?: if (!meta.isUnknownAccount && !meta.accountLast4.isNullOrBlank()) {
                val matching = accounts.filter { !it.archived && it.last4 == meta.accountLast4 }
                if (matching.size == 1) matching.first().id else null
            } else {
                null
            }
            ?: return null

        return db.withTransaction {
            val person = resolveOrCreatePerson(displayPerson, rawHandle = meta.merchantDisplay)
            rememberP2pChoice(
                rawMerchant = rawPerson,
                choiceType = memType,
                fallbackCategoryName = if (kind == LedgerKind.BORROW) "Other Income" else "Other",
                personId = person.id
            )
            val ledgerId = db.ledgerEntryDao().insert(
                LedgerEntryEntity(
                    personId = person.id,
                    kind = kind,
                    amountPaise = amt,
                    accountId = accountId,
                    dateEpochDay = cmd.dateEpochDay ?: DateUtils.todayEpochDay(),
                    note = cmd.note,
                    sourceInboxId = item.id
                )
            )
            db.inboxDao().update(
                item.copy(
                    status = "CONFIRMED",
                    updatedAt = System.currentTimeMillis()
                )
            )
            item.smsId?.let { sId ->
                db.smsRawDao().updateStatus(sId, SmsProcessStatus.CONFIRMED)
            }
            ledgerId
        }
    }
}
