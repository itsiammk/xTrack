package com.example.data.local

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface AccountDao {
    @Query("SELECT * FROM accounts ORDER BY archived ASC, id ASC")
    fun observeAll(): Flow<List<AccountEntity>>

    @Query("SELECT * FROM accounts WHERE archived = 0 ORDER BY id ASC")
    fun observeActive(): Flow<List<AccountEntity>>

    @Query("SELECT * FROM accounts")
    suspend fun getAll(): List<AccountEntity>

    @Query("SELECT * FROM accounts WHERE id = :id")
    suspend fun getById(id: Long): AccountEntity?

    @Query("SELECT * FROM accounts WHERE archived = 0 AND last4 = :last4 LIMIT 1")
    suspend fun findByLast4(last4: String): AccountEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(account: AccountEntity): Long

    @Update
    suspend fun update(account: AccountEntity)

    @Delete
    suspend fun delete(account: AccountEntity)

    @Query("SELECT COUNT(*) FROM transactions WHERE accountId = :accountId OR toAccountId = :accountId")
    suspend fun countTransactionsUsing(accountId: Long): Int

    @Query("SELECT COUNT(*) FROM ledger_entries WHERE accountId = :accountId")
    suspend fun countLedgerUsing(accountId: Long): Int

    @Query("DELETE FROM accounts")
    suspend fun deleteAll()
}

@Dao
interface CategoryDao {
    @Query("SELECT * FROM categories ORDER BY kind ASC, isDefault DESC, name ASC")
    fun observeAll(): Flow<List<CategoryEntity>>

    @Query("SELECT * FROM categories")
    suspend fun getAll(): List<CategoryEntity>

    @Query("SELECT * FROM categories WHERE id = :id")
    suspend fun getById(id: Long): CategoryEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(category: CategoryEntity): Long

    @Update
    suspend fun update(category: CategoryEntity)

    @Delete
    suspend fun delete(category: CategoryEntity)

    @Query("SELECT COUNT(*) FROM transactions WHERE categoryId = :categoryId")
    suspend fun countTransactionsUsing(categoryId: Long): Int

    @Query("UPDATE transactions SET categoryId = :toCategoryId WHERE categoryId = :fromCategoryId")
    suspend fun reassignTransactions(fromCategoryId: Long, toCategoryId: Long)

    @Query("DELETE FROM categories")
    suspend fun deleteAll()
}

@Dao
interface TransactionDao {
    @Query("SELECT * FROM transactions ORDER BY dateEpochDay DESC, createdAt DESC")
    fun observeAll(): Flow<List<TransactionEntity>>

    @Query("SELECT * FROM transactions WHERE dateEpochDay BETWEEN :startDay AND :endDay ORDER BY dateEpochDay DESC, createdAt DESC")
    fun observeInRange(startDay: Long, endDay: Long): Flow<List<TransactionEntity>>

    @Query("SELECT * FROM transactions ORDER BY dateEpochDay DESC, createdAt DESC")
    suspend fun getAll(): List<TransactionEntity>

    @Query("SELECT * FROM transactions WHERE dateEpochDay BETWEEN :startDay AND :endDay ORDER BY dateEpochDay DESC, createdAt DESC")
    suspend fun getInRange(startDay: Long, endDay: Long): List<TransactionEntity>

    @Query("SELECT * FROM transactions WHERE id = :id")
    suspend fun getById(id: Long): TransactionEntity?

    @Query("SELECT * FROM transactions ORDER BY dateEpochDay DESC, createdAt DESC LIMIT :limit")
    suspend fun getRecent(limit: Int): List<TransactionEntity>

    @Query("SELECT * FROM transactions ORDER BY createdAt DESC LIMIT 1")
    suspend fun getMostRecent(): TransactionEntity?

    @Query(
        "SELECT * FROM transactions WHERE amountPaise = :amountPaise AND accountId = :accountId " +
            "AND createdAt >= :sinceMillis ORDER BY createdAt DESC LIMIT 5"
    )
    suspend fun findPotentialDuplicates(amountPaise: Long, accountId: Long, sinceMillis: Long): List<TransactionEntity>

    @Query(
        "SELECT COALESCE(SUM(amountPaise), 0) FROM transactions " +
            "WHERE type = 'EXPENSE' AND categoryId = :categoryId AND dateEpochDay BETWEEN :startDay AND :endDay"
    )
    suspend fun sumExpenseForCategoryInRange(categoryId: Long, startDay: Long, endDay: Long): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(tx: TransactionEntity): Long

    @Update
    suspend fun update(tx: TransactionEntity)

    @Query("SELECT * FROM transactions WHERE upiRef = :upiRef LIMIT 1")
    suspend fun getByUpiRef(upiRef: String): TransactionEntity?

    @Query("SELECT * FROM transactions WHERE smsId = :smsId LIMIT 1")
    suspend fun getBySmsId(smsId: Long): TransactionEntity?

    @Query("SELECT * FROM transactions WHERE source = 'SMS' AND autoSaved = 1 ORDER BY createdAt DESC LIMIT :limit")
    fun observeRecentAutoSaved(limit: Int = 30): Flow<List<TransactionEntity>>

    @Query("SELECT * FROM transactions WHERE source = 'SMS' AND autoSaved = 1 ORDER BY createdAt DESC LIMIT :limit")
    suspend fun getRecentAutoSaved(limit: Int = 30): List<TransactionEntity>

    @Query("SELECT * FROM transactions WHERE amountPaise = :amountPaise AND createdAt BETWEEN :minMillis AND :maxMillis")
    suspend fun findInAmountAndTimeWindow(amountPaise: Long, minMillis: Long, maxMillis: Long): List<TransactionEntity>

    @Query("SELECT * FROM transactions WHERE type = 'EXPENSE' AND payee IS NOT NULL AND dateEpochDay >= :sinceDay")
    suspend fun findRecentExpensesForRefundMatch(sinceDay: Long): List<TransactionEntity>

    @Query("UPDATE transactions SET personId = NULL WHERE personId = :personId")
    suspend fun clearPersonReferences(personId: Long)

    @Query("DELETE FROM transactions WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM transactions")
    suspend fun deleteAll()
}

@Dao
interface ExpenseItemDao {
    @Query("SELECT * FROM expense_items")
    fun observeAll(): Flow<List<ExpenseItemEntity>>

    @Query("SELECT * FROM expense_items")
    suspend fun getAll(): List<ExpenseItemEntity>

    @Query("SELECT * FROM expense_items WHERE transactionId = :txId ORDER BY id ASC")
    suspend fun getForTransaction(txId: Long): List<ExpenseItemEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(items: List<ExpenseItemEntity>)

    @Query("DELETE FROM expense_items WHERE transactionId = :txId")
    suspend fun deleteForTransaction(txId: Long)

    @Query("DELETE FROM expense_items")
    suspend fun deleteAll()
}

@Dao
interface PersonDao {
    @Query("SELECT * FROM people ORDER BY name ASC")
    fun observeAll(): Flow<List<PersonEntity>>

    @Query("SELECT * FROM people ORDER BY name ASC")
    suspend fun getAll(): List<PersonEntity>

    @Query("SELECT * FROM people WHERE id = :id")
    suspend fun getById(id: Long): PersonEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(person: PersonEntity): Long

    @Update
    suspend fun update(person: PersonEntity)

    @Delete
    suspend fun delete(person: PersonEntity)

    @Query("DELETE FROM people")
    suspend fun deleteAll()
}

@Dao
interface LedgerEntryDao {
    @Query("SELECT * FROM ledger_entries ORDER BY dateEpochDay DESC, createdAt DESC")
    fun observeAll(): Flow<List<LedgerEntryEntity>>

    @Query("SELECT * FROM ledger_entries WHERE personId = :personId ORDER BY dateEpochDay DESC, createdAt DESC")
    fun observeForPerson(personId: Long): Flow<List<LedgerEntryEntity>>

    @Query("SELECT * FROM ledger_entries ORDER BY dateEpochDay DESC, createdAt DESC")
    suspend fun getAll(): List<LedgerEntryEntity>

    @Query("SELECT * FROM ledger_entries ORDER BY dateEpochDay DESC, createdAt DESC LIMIT :limit")
    suspend fun getRecent(limit: Int): List<LedgerEntryEntity>

    @Query("SELECT * FROM ledger_entries WHERE dateEpochDay BETWEEN :startDay AND :endDay ORDER BY dateEpochDay DESC, createdAt DESC")
    suspend fun getInRange(startDay: Long, endDay: Long): List<LedgerEntryEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entry: LedgerEntryEntity): Long

    @Update
    suspend fun update(entry: LedgerEntryEntity)

    @Query("DELETE FROM ledger_entries WHERE personId = :personId")
    suspend fun deleteForPerson(personId: Long)

    @Query("DELETE FROM ledger_entries WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM ledger_entries")
    suspend fun deleteAll()

    @Query(
        "SELECT personId AS personId, " +
            "COALESCE(SUM(CASE WHEN kind = 'LEND' OR kind = 'REPAY_PAID' THEN amountPaise " +
            "WHEN kind = 'BORROW' OR kind = 'REPAY_RECEIVED' THEN -amountPaise ELSE 0 END), 0) AS netPaise " +
            "FROM ledger_entries GROUP BY personId"
    )
    suspend fun getPersonNetBalances(): List<PersonNetBalanceRow>
}

data class PersonNetBalanceRow(
    val personId: Long,
    val netPaise: Long
)

@Dao
interface RecurringRuleDao {
    @Query("SELECT * FROM recurring_rules ORDER BY active DESC, nextDueEpochDay ASC")
    fun observeAll(): Flow<List<RecurringRuleEntity>>

    @Query("SELECT * FROM recurring_rules")
    suspend fun getAll(): List<RecurringRuleEntity>

    @Query("SELECT * FROM recurring_rules WHERE active = 1 AND nextDueEpochDay <= :todayEpochDay")
    suspend fun getDueRules(todayEpochDay: Long): List<RecurringRuleEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(rule: RecurringRuleEntity): Long

    @Update
    suspend fun update(rule: RecurringRuleEntity)

    @Query("DELETE FROM recurring_rules WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM recurring_rules")
    suspend fun deleteAll()
}

@Dao
interface BuyItemDao {
    @Query("SELECT * FROM buy_items ORDER BY done ASC, createdAt DESC")
    fun observeAll(): Flow<List<BuyItemEntity>>

    @Query("SELECT * FROM buy_items ORDER BY done ASC, createdAt DESC")
    suspend fun getAll(): List<BuyItemEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(item: BuyItemEntity): Long

    @Update
    suspend fun update(item: BuyItemEntity)

    @Query("DELETE FROM buy_items WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM buy_items")
    suspend fun deleteAll()
}

@Dao
interface TodoDao {
    @Query("SELECT * FROM todos ORDER BY done ASC, CASE WHEN dueEpochDay IS NULL THEN 99999999 ELSE dueEpochDay END ASC, createdAt DESC")
    fun observeAll(): Flow<List<TodoEntity>>

    @Query("SELECT * FROM todos ORDER BY done ASC, createdAt DESC")
    suspend fun getAll(): List<TodoEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(todo: TodoEntity): Long

    @Update
    suspend fun update(todo: TodoEntity)

    @Query("DELETE FROM todos WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM todos")
    suspend fun deleteAll()
}

@Dao
interface ReminderDao {
    @Query("SELECT * FROM reminders ORDER BY done ASC, epochDay ASC, timeOfDay ASC")
    fun observeAll(): Flow<List<ReminderEntity>>

    @Query("SELECT * FROM reminders ORDER BY done ASC, epochDay ASC")
    suspend fun getAll(): List<ReminderEntity>

    @Query("SELECT * FROM reminders WHERE done = 0")
    suspend fun getActive(): List<ReminderEntity>

    @Query("SELECT * FROM reminders WHERE id = :id")
    suspend fun getById(id: Long): ReminderEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(reminder: ReminderEntity): Long

    @Update
    suspend fun update(reminder: ReminderEntity)

    @Query("DELETE FROM reminders WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM reminders")
    suspend fun deleteAll()
}

@Dao
interface BudgetDao {
    @Query("SELECT * FROM budgets ORDER BY id ASC")
    fun observeAll(): Flow<List<BudgetEntity>>

    @Query("SELECT * FROM budgets")
    suspend fun getAll(): List<BudgetEntity>

    @Query("SELECT * FROM budgets WHERE categoryId = :categoryId LIMIT 1")
    suspend fun getForCategory(categoryId: Long): BudgetEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(budget: BudgetEntity): Long

    @Query("DELETE FROM budgets WHERE categoryId = :categoryId")
    suspend fun deleteForCategory(categoryId: Long)

    @Query("DELETE FROM budgets")
    suspend fun deleteAll()
}

@Dao
interface InboxDao {
    @Query("SELECT * FROM inbox_items ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<InboxItemEntity>>

    @Query("SELECT * FROM inbox_items WHERE status IN ('UNPARSED', 'PARSING', 'READY_TO_REVIEW', 'FAILED') ORDER BY createdAt DESC")
    fun observePending(): Flow<List<InboxItemEntity>>

    @Query("SELECT COUNT(*) FROM inbox_items WHERE status IN ('UNPARSED', 'PARSING', 'READY_TO_REVIEW', 'FAILED')")
    fun observePendingCount(): Flow<Int>

    @Query("SELECT * FROM inbox_items WHERE status = 'UNPARSED' ORDER BY createdAt ASC")
    suspend fun getUnparsed(): List<InboxItemEntity>

    @Query("UPDATE inbox_items SET status = 'UNPARSED', updatedAt = :nowMillis WHERE status = 'PARSING' AND updatedAt < :staleBeforeMillis")
    suspend fun resetStaleParsing(staleBeforeMillis: Long, nowMillis: Long): Int

    @Query("SELECT * FROM inbox_items WHERE id = :id")
    suspend fun getById(id: Long): InboxItemEntity?

    @Query("SELECT * FROM inbox_items ORDER BY createdAt DESC")
    suspend fun getAll(): List<InboxItemEntity>

    @Query("SELECT rawText FROM inbox_items WHERE status != 'DISCARDED'")
    suspend fun getActiveRawTexts(): List<String>

    @Query("DELETE FROM inbox_items WHERE status IN ('CONFIRMED', 'DISCARDED') AND updatedAt < :cutoffMillis")
    suspend fun pruneOldResolved(cutoffMillis: Long): Int

    @Query("SELECT * FROM inbox_items WHERE smsId IS NOT NULL AND status IN ('READY_TO_REVIEW', 'UNPARSED') ORDER BY createdAt DESC")
    suspend fun getPendingSmsItems(): List<InboxItemEntity>

    @Query("SELECT * FROM inbox_items WHERE smsId IS NOT NULL AND status IN ('READY_TO_REVIEW', 'UNPARSED') AND parsedJson LIKE '%' || :upiRef || '%' LIMIT 5")
    suspend fun findPendingSmsByUpiRefLike(upiRef: String): List<InboxItemEntity>

    @Query("UPDATE inbox_items SET smsId = NULL WHERE smsId IS NOT NULL")
    suspend fun clearAllSmsLinks()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(item: InboxItemEntity): Long

    @Update
    suspend fun update(item: InboxItemEntity)

    @Query("DELETE FROM inbox_items WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM inbox_items")
    suspend fun deleteAll()
}

@Dao
interface SmsRawDao {
    @Query("SELECT * FROM sms_raw ORDER BY receivedAt DESC LIMIT :limit")
    fun observeRecent(limit: Int = 100): Flow<List<SmsRawEntity>>

    @Query("SELECT * FROM sms_raw WHERE receivedAt >= :sinceMillis ORDER BY receivedAt DESC")
    fun observeSince(sinceMillis: Long): Flow<List<SmsRawEntity>>

    @Query("SELECT * FROM sms_raw WHERE processedStatus = 'IGNORED' ORDER BY receivedAt DESC LIMIT :limit")
    fun observeIgnored(limit: Int = 100): Flow<List<SmsRawEntity>>

    @Query("SELECT * FROM sms_raw WHERE id = :id")
    suspend fun getById(id: Long): SmsRawEntity?

    @Query("SELECT * FROM sms_raw WHERE sender = :sender AND body = :body AND ABS(receivedAt - :receivedAt) <= 120000 LIMIT 1")
    suspend fun findDuplicateRaw(sender: String, body: String, receivedAt: Long): SmsRawEntity?

    @Query("SELECT * FROM sms_raw WHERE contentHash = :hash AND contentHash != '' LIMIT 1")
    suspend fun findByContentHash(hash: String): SmsRawEntity?

    @Query("SELECT MAX(receivedAt) FROM sms_raw WHERE source IN ('LIVE', 'HISTORICAL')")
    suspend fun getLatestReceivedAt(): Long?

    @Query("SELECT * FROM sms_raw WHERE processedStatus IN ('FAILED', 'PENDING') AND retryCount < 4 ORDER BY receivedAt DESC LIMIT :limit")
    suspend fun getRetryable(limit: Int = 40): List<SmsRawEntity>

    @Query("SELECT * FROM sms_raw WHERE processedStatus = 'IGNORED' ORDER BY receivedAt DESC LIMIT :limit")
    suspend fun getIgnoredRecent(limit: Int = 100): List<SmsRawEntity>

    @Query("SELECT * FROM sms_raw ORDER BY receivedAt DESC")
    suspend fun getAll(): List<SmsRawEntity>

    @Query("SELECT * FROM sms_raw WHERE receivedAt BETWEEN :startMillis AND :endMillis ORDER BY receivedAt DESC")
    suspend fun getBetween(startMillis: Long, endMillis: Long): List<SmsRawEntity>

    @Query("SELECT COUNT(*) FROM sms_raw WHERE receivedAt >= :sinceMillis AND processedStatus = :status")
    suspend fun countStatusSince(sinceMillis: Long, status: String): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(sms: SmsRawEntity): Long

    @Update
    suspend fun update(sms: SmsRawEntity)

    @Query("UPDATE sms_raw SET processedStatus = :status WHERE id = :id")
    suspend fun updateStatus(id: Long, status: String)

    @Query("UPDATE sms_raw SET processedStatus = :status, dropReason = :reason WHERE id = :id")
    suspend fun updateStatusWithReason(id: Long, status: String, reason: String?)

    @Query("UPDATE sms_raw SET processedStatus = 'FAILED', retryCount = retryCount + 1, lastError = :error WHERE id = :id")
    suspend fun markFailed(id: Long, error: String?)

    @Query("DELETE FROM sms_raw WHERE processedStatus = 'IGNORED' AND id NOT IN (SELECT id FROM sms_raw WHERE processedStatus = 'IGNORED' ORDER BY receivedAt DESC LIMIT :keepCount)")
    suspend fun trimIgnored(keepCount: Int = 120): Int

    @Query("DELETE FROM sms_raw")
    suspend fun deleteAll()
}

@Dao
interface ParseTemplateDao {
    @Query("SELECT * FROM parse_templates ORDER BY id ASC")
    fun observeAll(): Flow<List<ParseTemplateEntity>>

    @Query("SELECT * FROM parse_templates ORDER BY id ASC")
    suspend fun getAll(): List<ParseTemplateEntity>

    @Query("SELECT * FROM parse_templates WHERE isEnabled = 1 ORDER BY id ASC")
    suspend fun getEnabled(): List<ParseTemplateEntity>

    @Query("SELECT * FROM parse_templates WHERE templateKey = :key LIMIT 1")
    suspend fun getByKey(key: String): ParseTemplateEntity?

    @Query("SELECT COUNT(*) FROM parse_templates")
    suspend fun count(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(template: ParseTemplateEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(templates: List<ParseTemplateEntity>)

    @Update
    suspend fun update(template: ParseTemplateEntity)

    @Query("UPDATE parse_templates SET isEnabled = :enabled WHERE id = :id")
    suspend fun setEnabled(id: Long, enabled: Boolean)

    @Query("UPDATE parse_templates SET hitCount = hitCount + 1, lastMatchedAt = :nowMillis WHERE id = :id")
    suspend fun incrementHit(id: Long, nowMillis: Long)

    @Query("UPDATE parse_templates SET missCount = missCount + 1 WHERE id = :id")
    suspend fun incrementMiss(id: Long)

    @Query("DELETE FROM parse_templates WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM parse_templates")
    suspend fun deleteAll()
}

@Dao
interface MerchantMemoryDao {
    @Query("SELECT * FROM merchant_memory ORDER BY displayName ASC")
    fun observeAll(): Flow<List<MerchantMemoryEntity>>

    @Query("SELECT * FROM merchant_memory")
    suspend fun getAll(): List<MerchantMemoryEntity>

    @Query("SELECT * FROM merchant_memory WHERE merchantKey = :key LIMIT 1")
    suspend fun getByKey(key: String): MerchantMemoryEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entry: MerchantMemoryEntity)

    @Query("DELETE FROM merchant_memory WHERE merchantKey = :key")
    suspend fun deleteByKey(key: String)

    @Query("DELETE FROM merchant_memory")
    suspend fun deleteAll()
}

@Dao
interface SmsEditRuleDao {
    @Query("SELECT * FROM sms_edit_rules ORDER BY updatedAtMillis DESC")
    fun observeAll(): Flow<List<SmsEditRuleEntity>>

    @Query("SELECT * FROM sms_edit_rules ORDER BY updatedAtMillis DESC")
    suspend fun getAll(): List<SmsEditRuleEntity>

    @Query("SELECT * FROM sms_edit_rules WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): SmsEditRuleEntity?

    @Query("SELECT COUNT(*) FROM sms_edit_rules")
    suspend fun count(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(rule: SmsEditRuleEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(rules: List<SmsEditRuleEntity>)

    @Query("DELETE FROM sms_edit_rules WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM sms_edit_rules WHERE id IN (:ids)")
    suspend fun deleteByIds(ids: Set<String>)

    @Query("DELETE FROM sms_edit_rules")
    suspend fun deleteAll()
}
