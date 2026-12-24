package com.example.data.local

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

object AccountType {
    const val BANK = "BANK"
    const val CASH = "CASH"
    const val UPI = "UPI"
    const val CREDIT_CARD = "CREDIT_CARD"
    val all = listOf(BANK, CASH, UPI, CREDIT_CARD)
}

object CategoryKind {
    const val EXPENSE = "EXPENSE"
    const val INCOME = "INCOME"
}

object TransactionType {
    const val EXPENSE = "EXPENSE"
    const val INCOME = "INCOME"
    const val TRANSFER = "TRANSFER"
}

object LedgerKind {
    const val LEND = "LEND"
    const val BORROW = "BORROW"
    const val REPAY_RECEIVED = "REPAY_RECEIVED"
    const val REPAY_PAID = "REPAY_PAID"
}

object RecurringFrequency {
    const val MONTHLY = "MONTHLY"
    const val WEEKLY = "WEEKLY"
    const val YEARLY = "YEARLY"
}

object BuyDueType {
    const val TODAY = "TODAY"
    const val WEEK = "WEEK"
    const val MONTH = "MONTH"
    const val DATE = "DATE"
    const val NONE = "NONE"
}

object ReminderRepeat {
    const val NONE = "NONE"
    const val DAILY = "DAILY"
    const val WEEKLY = "WEEKLY"
    const val MONTHLY = "MONTHLY"
    const val YEARLY = "YEARLY"
}

object InboxInputType {
    const val VOICE = "VOICE"
    const val TEXT = "TEXT"
}

object InboxStatus {
    const val UNPARSED = "UNPARSED"
    const val PARSING = "PARSING"
    const val READY_TO_REVIEW = "READY_TO_REVIEW"
    const val CONFIRMED = "CONFIRMED"
    const val DISCARDED = "DISCARDED"
    const val FAILED = "FAILED"
}

object ParseErrorCode {
    const val OFFLINE = "OFFLINE"
    const val TIMEOUT = "TIMEOUT"
    const val QUOTA = "QUOTA"
    const val INVALID_JSON = "INVALID_JSON"
    const val UNKNOWN = "UNKNOWN"
}

object TransactionSource {
    const val MANUAL = "Manual"
    const val SMS = "SMS"
    const val NOTIFICATION = "Notification"
}

object SmsProcessStatus {
    const val PENDING = "PENDING"
    const val AUTO_SAVED = "AUTO_SAVED"
    const val CONFIRMED = "CONFIRMED"
    const val NEEDS_REVIEW = "NEEDS_REVIEW"
    const val IGNORED = "IGNORED"
    const val MERGED_DUPLICATE = "MERGED_DUPLICATE"
    const val REFUND_NETTED = "REFUND_NETTED"
    const val UNDONE = "UNDONE"
    const val FAILED = "FAILED"
}

object TemplateCreator {
    const val STARTER = "STARTER"
    const val GEMINI = "GEMINI"
    const val USER = "USER"
}

object MerchantMemoryType {
    const val EXPENSE = "EXPENSE"
    const val INCOME = "INCOME"
    const val LEDGER_LEND = "LEDGER_LEND"
    const val LEDGER_BORROW = "LEDGER_BORROW"
    const val TRANSFER = "TRANSFER"
}

object SmsPaymentMode {
    const val UPI = "UPI"
    const val CARD = "CARD"
    const val NEFT = "NEFT"
    const val IMPS = "IMPS"
    const val ATM = "ATM"
    const val BANK = "BANK"
    const val OTHER = "OTHER"
}

@Entity(tableName = "accounts")
data class AccountEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val type: String, // BANK | CASH | UPI | CREDIT_CARD
    val openingBalancePaise: Long = 0L,
    val archived: Boolean = false,
    val creditLimitPaise: Long? = null,
    val statementDay: Int? = null, // 1..31
    val dueDay: Int? = null, // 1..31
    val last4: String? = null // optional 4-digit card/account suffix for SMS auto-mapping
)

@Entity(tableName = "categories")
data class CategoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val icon: String,
    val colorHex: String,
    val kind: String, // EXPENSE | INCOME
    val isDefault: Boolean = false
)

@Entity(
    tableName = "transactions",
    indices = [
        Index(value = ["dateEpochDay"]),
        Index(value = ["categoryId"]),
        Index(value = ["accountId"]),
        Index(value = ["personId"]),
        Index(value = ["createdAt"]),
        Index(value = ["accountId", "amountPaise", "createdAt"]),
        Index(value = ["upiRef"]),
        Index(value = ["smsId"])
    ]
)
data class TransactionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val type: String, // EXPENSE | INCOME | TRANSFER
    val amountPaise: Long,
    val accountId: Long,
    val toAccountId: Long? = null,
    val categoryId: Long? = null,
    val personId: Long? = null,
    val payee: String? = null,
    val note: String? = null,
    val dateEpochDay: Long,
    val createdAt: Long = System.currentTimeMillis(),
    val sourceInboxId: Long? = null,
    val source: String = TransactionSource.MANUAL, // Manual | SMS
    val smsId: Long? = null,
    val upiRef: String? = null,
    val confidence: Int = 100, // 0..100
    val autoSaved: Boolean = false,
    val refundedPaise: Long = 0L,
    val linkedBuyId: Long? = null,
    val voucherSavedPaise: Long = 0L
)

@Entity(
    tableName = "expense_items",
    foreignKeys = [
        ForeignKey(
            entity = TransactionEntity::class,
            parentColumns = ["id"],
            childColumns = ["transactionId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["transactionId"])]
)
data class ExpenseItemEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val transactionId: Long,
    val name: String,
    val amountPaise: Long
)

@Entity(tableName = "people")
data class PersonEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val aliases: String = "" // comma-separated aliases
)

@Entity(
    tableName = "ledger_entries",
    indices = [Index(value = ["personId"]), Index(value = ["accountId"]), Index(value = ["dateEpochDay"])]
)
data class LedgerEntryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val personId: Long,
    val kind: String, // LEND | BORROW | REPAY_RECEIVED | REPAY_PAID
    val amountPaise: Long,
    val accountId: Long,
    val dateEpochDay: Long,
    val note: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val sourceInboxId: Long? = null,
    val estimatedPricePaise: Long? = null,
    val impulseWaitUntilMillis: Long? = null,
    val linkedOfferId: Long? = null
)

@Entity(tableName = "recurring_rules")
data class RecurringRuleEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val amountPaise: Long,
    val accountId: Long,
    val categoryId: Long,
    val frequency: String, // MONTHLY | WEEKLY | YEARLY
    val dayOfPeriod: Int, // dayOfMonth (1..31) or dayOfWeek (1..7)
    val nextDueEpochDay: Long,
    val active: Boolean = true
)

@Entity(tableName = "buy_items")
data class BuyItemEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val dueType: String, // TODAY | WEEK | MONTH | DATE | NONE
    val dueEpochDay: Long? = null,
    val done: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    val sourceInboxId: Long? = null,
    val estimatedPricePaise: Long? = null,
    val impulseWaitUntilMillis: Long? = null,
    val linkedOfferId: Long? = null
)

@Entity(
    tableName = "todos",
    indices = [Index(value = ["done", "dueEpochDay"])]
)
data class TodoEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val dueEpochDay: Long? = null,
    val done: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    val sourceInboxId: Long? = null
)

@Entity(
    tableName = "reminders",
    indices = [Index(value = ["done", "epochDay"])]
)
data class ReminderEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val epochDay: Long,
    val timeOfDay: String = "09:00", // HH:mm
    val repeat: String = ReminderRepeat.NONE, // NONE | DAILY | WEEKLY | MONTHLY | YEARLY
    val note: String? = null,
    val done: Boolean = false,
    val notifyDayBefore: Boolean = true,
    val createdAt: Long = System.currentTimeMillis(),
    val sourceInboxId: Long? = null,
    val anchorDay: Int = 0, // preserved day-of-month (1..31) for drift-free monthly/yearly recurrence
    val completedAt: Long? = null // exact epoch millis when this reminder (or recurring occurrence) was completed
)

@Entity(
    tableName = "budgets",
    indices = [Index(value = ["categoryId"], unique = true)]
)
data class BudgetEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val categoryId: Long,
    val monthlyLimitPaise: Long
)

@Entity(
    tableName = "inbox_items",
    indices = [
        Index(value = ["status"]),
        Index(value = ["status", "updatedAt"]),
        Index(value = ["smsId"])
    ]
)
data class InboxItemEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val rawText: String,
    val inputType: String, // VOICE | TEXT
    val status: String, // UNPARSED | PARSING | READY_TO_REVIEW | CONFIRMED | DISCARDED | FAILED
    val errorCode: String? = null,
    val parsedJson: String? = null,
    val attempts: Int = 0,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val smsId: Long? = null,
    val confidence: Int? = null
)

@Entity(
    tableName = "sms_raw",
    indices = [
        Index(value = ["receivedAt"]),
        Index(value = ["processedStatus"]),
        Index(value = ["sender", "receivedAt"]),
        Index(value = ["contentHash"])
    ]
)
data class SmsRawEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sender: String,
    val body: String,
    val receivedAt: Long,
    val processedStatus: String = SmsProcessStatus.PENDING,
    val contentHash: String = "",
    val simSlot: Int = -1,
    val source: String = "LIVE", // LIVE | HISTORICAL | NOTIFICATION | MANUAL_TEST
    val dropReason: String? = null,
    val retryCount: Int = 0,
    val lastError: String? = null
)

@Entity(
    tableName = "parse_templates",
    indices = [
        Index(value = ["senderPattern"]),
        Index(value = ["createdBy"]),
        Index(value = ["templateKey"])
    ]
)
data class ParseTemplateEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val senderPattern: String,
    val regex: String,
    val fieldMap: String, // JSON map of capture group indices -> field names + fixed metadata
    val createdBy: String = TemplateCreator.STARTER, // STARTER | GEMINI | USER
    val version: Int = 1,
    val isEnabled: Boolean = true,
    val hitCount: Int = 0,
    val missCount: Int = 0,
    val lastMatchedAt: Long? = null,
    val templateKey: String? = null
)

@Entity(tableName = "merchant_memory")
data class MerchantMemoryEntity(
    @PrimaryKey val merchantKey: String,
    val displayName: String,
    val category: String,
    val type: String = MerchantMemoryType.EXPENSE, // EXPENSE | INCOME | LEDGER_LEND | LEDGER_BORROW | TRANSFER
    val preferredAccountId: Long? = null,
    val personId: Long? = null,
    val hitCount: Int = 1,
    val source: String = "USER",
    val updatedAt: Long = 0L
)

@Entity(
    tableName = "sms_edit_rules",
    indices = [
        Index(value = ["kind"]),
        Index(value = ["signature"]),
        Index(value = ["updatedAtMillis"])
    ]
)
data class SmsEditRuleEntity(
    @PrimaryKey val id: String,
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
