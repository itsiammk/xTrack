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
        return db.transactionDao().getAll()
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
        fallbackCategoryName: String = "Other"
    ) {
        val key = MerchantNormalizer.normalizeKey(rawMerchant)
        if (key.isEmpty()) return
        val display = MerchantNormalizer.toDisplayName(rawMerchant) ?: rawMerchant!!.trim()
        db.merchantMemoryDao().upsert(
            MerchantMemoryEntity(
                merchantKey = key,
                displayName = display,
                category = fallbackCategoryName,
                type = choiceType
            )
        )
    }

    suspend fun resolveOrCreatePerson(displayName: String): PersonEntity {
        val clean = displayName.trim()
        val existing = db.personDao().getAll().firstOrNull { p ->
            p.name.equals(clean, ignoreCase = true) ||
                p.aliases.split(',').any { it.trim().equals(clean, ignoreCase = true) }
        }
        if (existing != null) return existing
        val id = db.personDao().insert(PersonEntity(name = clean))
        return PersonEntity(id = id, name = clean)
    }

    /**
     * Converts a pending P2P SMS inbox item into either a Ledger entry (Lend/Borrow)
     * and saves the user's choice into merchant_memory so future payments to this person
     * are routed automatically without asking again.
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

        rememberP2pChoice(
            rawMerchant = rawPerson,
            choiceType = memType,
            fallbackCategoryName = if (kind == LedgerKind.BORROW) "Other Income" else "Other"
        )

        val accountId = cmd.accountId
            ?: meta.accountLast4?.let { l4 -> accounts.firstOrNull { it.last4 == l4 }?.id }
            ?: accounts.firstOrNull { !it.archived }?.id
            ?: return null

        return db.withTransaction {
            val person = resolveOrCreatePerson(displayPerson)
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
