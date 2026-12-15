package com.example.data.repository

import androidx.room.withTransaction
import com.example.data.local.AccountEntity
import com.example.data.local.AccountType
import com.example.data.local.BudgetEntity
import com.example.data.local.BuyItemEntity
import com.example.data.local.CategoryEntity
import com.example.data.local.CategoryKind
import com.example.data.local.ExpenseItemEntity
import com.example.data.local.InboxItemEntity
import com.example.data.local.LedgerEntryEntity
import com.example.data.local.LedgerKind
import com.example.data.local.PersonEntity
import com.example.data.local.RecurringRuleEntity
import com.example.data.local.ReminderEntity
import com.example.data.local.ReminderRepeat
import com.example.data.local.TodoEntity
import com.example.data.local.TransactionEntity
import com.example.data.local.TransactionType
import com.example.data.local.XTrackDatabase
import com.example.domain.util.DateUtils
import kotlinx.coroutines.flow.Flow

data class ReminderToggleResult(
    val updatedReminder: ReminderEntity,
    val createdHistoryId: Long?
)

class XTrackRepository(val db: XTrackDatabase) {
    val accounts: Flow<List<AccountEntity>> = db.accountDao().observeAll()
    val activeAccounts: Flow<List<AccountEntity>> = db.accountDao().observeActive()
    val categories: Flow<List<CategoryEntity>> = db.categoryDao().observeAll()
    val transactions: Flow<List<TransactionEntity>> = db.transactionDao().observeAll()
    val expenseItems: Flow<List<ExpenseItemEntity>> = db.expenseItemDao().observeAll()
    val people: Flow<List<PersonEntity>> = db.personDao().observeAll()
    val ledgerEntries: Flow<List<LedgerEntryEntity>> = db.ledgerEntryDao().observeAll()
    val recurringRules: Flow<List<RecurringRuleEntity>> = db.recurringRuleDao().observeAll()
    val buyItems: Flow<List<BuyItemEntity>> = db.buyItemDao().observeAll()
    val todos: Flow<List<TodoEntity>> = db.todoDao().observeAll()
    val reminders: Flow<List<ReminderEntity>> = db.reminderDao().observeAll()
    val budgets: Flow<List<BudgetEntity>> = db.budgetDao().observeAll()
    val inboxItems: Flow<List<InboxItemEntity>> = db.inboxDao().observeAll()
    val pendingInboxCount: Flow<Int> = db.inboxDao().observePendingCount()

    /** Ensures structural default accounts and categories exist on first launch. No fake transactions. */
    suspend fun ensureDefaultsSeeded() {
        db.withTransaction {
            if (db.accountDao().getAll().isEmpty()) {
                db.accountDao().insert(AccountEntity(name = "UPI", type = AccountType.UPI, openingBalancePaise = 0L))
                db.accountDao().insert(AccountEntity(name = "Bank", type = AccountType.BANK, openingBalancePaise = 0L))
                db.accountDao().insert(AccountEntity(name = "Cash", type = AccountType.CASH, openingBalancePaise = 0L))
                db.accountDao().insert(AccountEntity(name = "Credit Card", type = AccountType.CREDIT_CARD, openingBalancePaise = 0L))
            }
            if (db.categoryDao().getAll().isEmpty()) {
                val defaults = listOf(
                    CategoryEntity(name = "Groceries", icon = "groceries", colorHex = "#16A34A", kind = CategoryKind.EXPENSE, isDefault = true),
                    CategoryEntity(name = "Food & Dining", icon = "food", colorHex = "#D97706", kind = CategoryKind.EXPENSE, isDefault = true),
                    CategoryEntity(name = "Transport", icon = "transport", colorHex = "#3B82F6", kind = CategoryKind.EXPENSE, isDefault = true),
                    CategoryEntity(name = "Home & Rent", icon = "home", colorHex = "#18181B", kind = CategoryKind.EXPENSE, isDefault = true),
                    CategoryEntity(name = "Bills & Utilities", icon = "bills", colorHex = "#7C3AED", kind = CategoryKind.EXPENSE, isDefault = true),
                    CategoryEntity(name = "Shopping", icon = "shopping", colorHex = "#E11D48", kind = CategoryKind.EXPENSE, isDefault = true),
                    CategoryEntity(name = "Health", icon = "health", colorHex = "#0891B2", kind = CategoryKind.EXPENSE, isDefault = true),
                    CategoryEntity(name = "Entertainment", icon = "entertainment", colorHex = "#52525B", kind = CategoryKind.EXPENSE, isDefault = true),
                    CategoryEntity(name = "Education", icon = "education", colorHex = "#3B82F6", kind = CategoryKind.EXPENSE, isDefault = true),
                    CategoryEntity(name = "Other", icon = "other", colorHex = "#71717A", kind = CategoryKind.EXPENSE, isDefault = true),
                    CategoryEntity(name = "Salary", icon = "salary", colorHex = "#16A34A", kind = CategoryKind.INCOME, isDefault = true),
                    CategoryEntity(name = "Freelance", icon = "freelance", colorHex = "#3B82F6", kind = CategoryKind.INCOME, isDefault = true),
                    CategoryEntity(name = "Gift & Refund", icon = "gift", colorHex = "#D97706", kind = CategoryKind.INCOME, isDefault = true),
                    CategoryEntity(name = "Other Income", icon = "other", colorHex = "#71717A", kind = CategoryKind.INCOME, isDefault = true)
                )
                defaults.forEach { db.categoryDao().insert(it) }
            }
        }
    }

    // Account balances: opening + credits - debits
    fun computeAccountBalances(
        accounts: List<AccountEntity>,
        transactions: List<TransactionEntity>,
        ledgerEntries: List<LedgerEntryEntity>
    ): Map<Long, Long> {
        val map = accounts.associate { it.id to it.openingBalancePaise }.toMutableMap()
        for (tx in transactions) {
            when (tx.type) {
                TransactionType.INCOME -> {
                    map[tx.accountId] = (map[tx.accountId] ?: 0L) + tx.amountPaise
                }
                TransactionType.EXPENSE -> {
                    map[tx.accountId] = (map[tx.accountId] ?: 0L) - tx.amountPaise
                }
                TransactionType.TRANSFER -> {
                    map[tx.accountId] = (map[tx.accountId] ?: 0L) - tx.amountPaise
                    tx.toAccountId?.let { toId ->
                        map[toId] = (map[toId] ?: 0L) + tx.amountPaise
                    }
                }
            }
        }
        for (le in ledgerEntries) {
            when (le.kind) {
                LedgerKind.REPAY_RECEIVED, LedgerKind.BORROW -> {
                    map[le.accountId] = (map[le.accountId] ?: 0L) + le.amountPaise
                }
                LedgerKind.LEND, LedgerKind.REPAY_PAID -> {
                    map[le.accountId] = (map[le.accountId] ?: 0L) - le.amountPaise
                }
            }
        }
        return map
    }

    // Person balances: positive = they owe me, negative = I owe them
    fun computePersonBalances(
        people: List<PersonEntity>,
        ledgerEntries: List<LedgerEntryEntity>
    ): Map<Long, Long> {
        val map = people.associate { it.id to 0L }.toMutableMap()
        for (le in ledgerEntries) {
            val delta = when (le.kind) {
                LedgerKind.LEND -> le.amountPaise
                LedgerKind.BORROW -> -le.amountPaise
                LedgerKind.REPAY_RECEIVED -> -le.amountPaise
                LedgerKind.REPAY_PAID -> le.amountPaise
                else -> 0L
            }
            map[le.personId] = (map[le.personId] ?: 0L) + delta
        }
        return map
    }

    suspend fun saveTransaction(tx: TransactionEntity, items: List<ExpenseItemEntity> = emptyList()): Long {
        return db.withTransaction {
            val txId = if (tx.id == 0L) {
                db.transactionDao().insert(tx)
            } else {
                db.transactionDao().update(tx)
                db.expenseItemDao().deleteForTransaction(tx.id)
                tx.id
            }
            if (items.isNotEmpty()) {
                db.expenseItemDao().insertAll(items.map { it.copy(id = 0, transactionId = txId) })
            }
            txId
        }
    }

    suspend fun deleteTransaction(txId: Long): Pair<TransactionEntity, List<ExpenseItemEntity>>? {
        return db.withTransaction {
            val existing = db.transactionDao().getById(txId) ?: return@withTransaction null
            val items = db.expenseItemDao().getForTransaction(txId)
            db.transactionDao().deleteById(txId)
            existing to items
        }
    }

    suspend fun restoreTransaction(tx: TransactionEntity, items: List<ExpenseItemEntity>) {
        db.withTransaction {
            val newId = db.transactionDao().insert(tx)
            if (items.isNotEmpty()) {
                db.expenseItemDao().insertAll(items.map { it.copy(id = 0, transactionId = newId) })
            }
        }
    }

    suspend fun insertAccount(account: AccountEntity): Long = db.accountDao().insert(account)
    suspend fun updateAccount(account: AccountEntity) = db.accountDao().update(account)
    suspend fun canDeleteAccount(accountId: Long): Boolean {
        return db.accountDao().countTransactionsUsing(accountId) == 0 &&
            db.accountDao().countLedgerUsing(accountId) == 0
    }
    suspend fun deleteAccount(account: AccountEntity) = db.accountDao().delete(account)

    suspend fun insertCategory(category: CategoryEntity): Long = db.categoryDao().insert(category)
    suspend fun updateCategory(category: CategoryEntity) = db.categoryDao().update(category)
    suspend fun countCategoryUsage(categoryId: Long): Int = db.categoryDao().countTransactionsUsing(categoryId)
    suspend fun deleteCategory(category: CategoryEntity, reassignToId: Long? = null) {
        db.withTransaction {
            if (reassignToId != null) {
                db.categoryDao().reassignTransactions(category.id, reassignToId)
            }
            db.budgetDao().deleteForCategory(category.id)
            db.categoryDao().delete(category)
        }
    }

    suspend fun upsertBudget(categoryId: Long, limitPaise: Long) {
        val existing = db.budgetDao().getForCategory(categoryId)
        if (limitPaise <= 0L) {
            db.budgetDao().deleteForCategory(categoryId)
        } else {
            db.budgetDao().upsert(BudgetEntity(id = existing?.id ?: 0, categoryId = categoryId, monthlyLimitPaise = limitPaise))
        }
    }

    suspend fun insertPerson(person: PersonEntity): Long = db.personDao().insert(person)
    suspend fun updatePerson(person: PersonEntity) = db.personDao().update(person)
    suspend fun deletePersonWithEntries(person: PersonEntity) {
        db.withTransaction {
            db.ledgerEntryDao().deleteForPerson(person.id)
            db.transactionDao().clearPersonReferences(person.id)
            db.personDao().delete(person)
        }
    }

    suspend fun saveLedgerEntry(entry: LedgerEntryEntity): Long = db.ledgerEntryDao().insert(entry)
    suspend fun deleteLedgerEntry(id: Long) = db.ledgerEntryDao().deleteById(id)

    suspend fun saveBuyItem(item: BuyItemEntity): Long {
        return if (item.id == 0L) db.buyItemDao().insert(item) else {
            db.buyItemDao().update(item); item.id
        }
    }
    suspend fun deleteBuyItem(id: Long) = db.buyItemDao().deleteById(id)

    suspend fun saveTodo(todo: TodoEntity): Long {
        return if (todo.id == 0L) db.todoDao().insert(todo) else {
            db.todoDao().update(todo); todo.id
        }
    }
    suspend fun deleteTodo(id: Long) = db.todoDao().deleteById(id)

    suspend fun saveReminder(reminder: ReminderEntity): Long {
        return if (reminder.id == 0L) db.reminderDao().insert(reminder) else {
            db.reminderDao().update(reminder); reminder.id
        }
    }
    suspend fun deleteReminder(id: Long) = db.reminderDao().deleteById(id)

    /**
     * Atomically completes or reopens a reminder.
     * When completing a repeating reminder:
     * - If [scheduleNext] is true, stores a full completed history snapshot row AND advances the active reminder to the next anchored occurrence.
     * - If [scheduleNext] is false, marks this reminder completed (recorded in Completed history) without creating a future occurrence.
     */
    suspend fun toggleReminderCompletion(
        reminder: ReminderEntity,
        scheduleNext: Boolean = true
    ): ReminderToggleResult {
        return db.withTransaction {
            val now = System.currentTimeMillis()
            val anchor = if (reminder.anchorDay in 1..31) {
                reminder.anchorDay
            } else {
                DateUtils.epochDayToYmd(reminder.epochDay).third
            }
            if (!reminder.done && reminder.repeat != ReminderRepeat.NONE && scheduleNext) {
                val historyEntry = reminder.copy(
                    id = 0L,
                    done = true,
                    notifyDayBefore = false,
                    anchorDay = anchor,
                    completedAt = now
                )
                val historyId = db.reminderDao().insert(historyEntry)
                val nextDay = DateUtils.nextReminderEpochDay(reminder.epochDay, reminder.repeat, anchor)
                val nextActive = reminder.copy(
                    epochDay = nextDay,
                    done = false,
                    anchorDay = anchor,
                    completedAt = null
                )
                db.reminderDao().update(nextActive)
                ReminderToggleResult(updatedReminder = nextActive, createdHistoryId = historyId)
            } else if (!reminder.done) {
                val completed = reminder.copy(done = true, anchorDay = anchor, completedAt = now)
                db.reminderDao().update(completed)
                ReminderToggleResult(updatedReminder = completed, createdHistoryId = null)
            } else {
                val reopened = reminder.copy(done = false, completedAt = null)
                db.reminderDao().update(reopened)
                ReminderToggleResult(updatedReminder = reopened, createdHistoryId = null)
            }
        }
    }

    suspend fun undoReminderToggle(originalReminder: ReminderEntity, createdHistoryId: Long?) {
        db.withTransaction {
            if (createdHistoryId != null) {
                db.reminderDao().deleteById(createdHistoryId)
            }
            db.reminderDao().update(originalReminder)
        }
    }

    suspend fun saveRecurringRule(rule: RecurringRuleEntity): Long {
        return if (rule.id == 0L) db.recurringRuleDao().insert(rule) else {
            db.recurringRuleDao().update(rule); rule.id
        }
    }
    suspend fun deleteRecurringRule(id: Long) = db.recurringRuleDao().deleteById(id)

    suspend fun insertInboxItem(item: InboxItemEntity): Long = db.inboxDao().insert(item)
    suspend fun updateInboxItem(item: InboxItemEntity) = db.inboxDao().update(item)
    suspend fun deleteInboxItem(id: Long) = db.inboxDao().deleteById(id)
    suspend fun getInboxItem(id: Long): InboxItemEntity? = db.inboxDao().getById(id)
    suspend fun getUnparsedInbox(): List<InboxItemEntity> = db.inboxDao().getUnparsed()
}
