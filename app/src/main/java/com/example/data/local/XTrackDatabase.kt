package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.example.rewards.RewardAccountEntity
import com.example.rewards.RewardCardEntity
import com.example.rewards.RewardDao
import com.example.rewards.RewardOfferEntity
import com.example.rewards.RewardRedemptionEntity

@Database(
    entities = [
        AccountEntity::class,
        CategoryEntity::class,
        TransactionEntity::class,
        ExpenseItemEntity::class,
        PersonEntity::class,
        LedgerEntryEntity::class,
        RecurringRuleEntity::class,
        BuyItemEntity::class,
        TodoEntity::class,
        ReminderEntity::class,
        BudgetEntity::class,
        InboxItemEntity::class,
        RewardAccountEntity::class,
        RewardCardEntity::class,
        RewardOfferEntity::class,
        RewardRedemptionEntity::class,
        SmsRawEntity::class,
        ParseTemplateEntity::class,
        MerchantMemoryEntity::class,
        SmsEditRuleEntity::class
    ],
    version = 9,
    exportSchema = true
)
abstract class XTrackDatabase : RoomDatabase() {
    abstract fun accountDao(): AccountDao
    abstract fun categoryDao(): CategoryDao
    abstract fun transactionDao(): TransactionDao
    abstract fun expenseItemDao(): ExpenseItemDao
    abstract fun personDao(): PersonDao
    abstract fun ledgerEntryDao(): LedgerEntryDao
    abstract fun recurringRuleDao(): RecurringRuleDao
    abstract fun buyItemDao(): BuyItemDao
    abstract fun todoDao(): TodoDao
    abstract fun reminderDao(): ReminderDao
    abstract fun budgetDao(): BudgetDao
    abstract fun inboxDao(): InboxDao
    abstract fun rewardDao(): RewardDao
    abstract fun smsRawDao(): SmsRawDao
    abstract fun parseTemplateDao(): ParseTemplateDao
    abstract fun merchantMemoryDao(): MerchantMemoryDao
    abstract fun smsEditRuleDao(): SmsEditRuleDao

    companion object {
        const val DB_NAME = "xtrack.db"

        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE reminders ADD COLUMN anchorDay INTEGER NOT NULL DEFAULT 0")
            }
        }

        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE reminders ADD COLUMN completedAt INTEGER")
            }
        }

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `reward_accounts` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `name` TEXT NOT NULL,
                        `sortOrder` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `reward_cards` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `accountId` INTEGER NOT NULL,
                        `name` TEXT NOT NULL,
                        `type` TEXT NOT NULL,
                        `last4` TEXT,
                        FOREIGN KEY(`accountId`) REFERENCES `reward_accounts`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_reward_cards_accountId` ON `reward_cards` (`accountId`)")
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `reward_offers` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `cardId` INTEGER NOT NULL,
                        `title` TEXT NOT NULL,
                        `frequency` TEXT NOT NULL,
                        `customIntervalMonths` INTEGER,
                        `cycleBasis` TEXT NOT NULL,
                        `anchorDate` INTEGER,
                        `valueInr` INTEGER,
                        `notes` TEXT NOT NULL,
                        `isActive` INTEGER NOT NULL,
                        FOREIGN KEY(`cardId`) REFERENCES `reward_cards`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_reward_offers_cardId` ON `reward_offers` (`cardId`)")
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `reward_redemptions` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `offerId` INTEGER NOT NULL,
                        `cycleKey` TEXT NOT NULL,
                        `redeemedOn` INTEGER NOT NULL,
                        `valueInr` INTEGER,
                        `codeEncrypted` TEXT,
                        `isCodeUsed` INTEGER NOT NULL,
                        `codeExpiry` INTEGER,
                        FOREIGN KEY(`offerId`) REFERENCES `reward_offers`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_reward_redemptions_offerId_cycleKey` ON `reward_redemptions` (`offerId`, `cycleKey`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_reward_redemptions_offerId` ON `reward_redemptions` (`offerId`)")
            }
        }

        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE accounts ADD COLUMN creditLimitPaise INTEGER")
                db.execSQL("ALTER TABLE accounts ADD COLUMN statementDay INTEGER")
                db.execSQL("ALTER TABLE accounts ADD COLUMN dueDay INTEGER")
            }
        }

        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_transactions_createdAt` ON `transactions` (`createdAt`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_transactions_accountId_amountPaise_createdAt` ON `transactions` (`accountId`, `amountPaise`, `createdAt`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_todos_done_dueEpochDay` ON `todos` (`done`, `dueEpochDay`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_reminders_done_epochDay` ON `reminders` (`done`, `epochDay`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_inbox_items_status_updatedAt` ON `inbox_items` (`status`, `updatedAt`)")
            }
        }

        val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE accounts ADD COLUMN last4 TEXT")
                db.execSQL("ALTER TABLE transactions ADD COLUMN source TEXT NOT NULL DEFAULT 'Manual'")
                db.execSQL("ALTER TABLE transactions ADD COLUMN smsId INTEGER")
                db.execSQL("ALTER TABLE transactions ADD COLUMN upiRef TEXT")
                db.execSQL("ALTER TABLE transactions ADD COLUMN confidence INTEGER NOT NULL DEFAULT 100")
                db.execSQL("ALTER TABLE transactions ADD COLUMN autoSaved INTEGER NOT NULL DEFAULT 0")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_transactions_upiRef` ON `transactions` (`upiRef`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_transactions_smsId` ON `transactions` (`smsId`)")

                db.execSQL("ALTER TABLE inbox_items ADD COLUMN smsId INTEGER")
                db.execSQL("ALTER TABLE inbox_items ADD COLUMN confidence INTEGER")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_inbox_items_smsId` ON `inbox_items` (`smsId`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `sms_raw` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `sender` TEXT NOT NULL,
                        `body` TEXT NOT NULL,
                        `receivedAt` INTEGER NOT NULL,
                        `processedStatus` TEXT NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_sms_raw_receivedAt` ON `sms_raw` (`receivedAt`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_sms_raw_processedStatus` ON `sms_raw` (`processedStatus`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_sms_raw_sender_receivedAt` ON `sms_raw` (`sender`, `receivedAt`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `parse_templates` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `senderPattern` TEXT NOT NULL,
                        `regex` TEXT NOT NULL,
                        `fieldMap` TEXT NOT NULL,
                        `createdBy` TEXT NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_parse_templates_senderPattern` ON `parse_templates` (`senderPattern`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_parse_templates_createdBy` ON `parse_templates` (`createdBy`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `merchant_memory` (
                        `merchantKey` TEXT PRIMARY KEY NOT NULL,
                        `displayName` TEXT NOT NULL,
                        `category` TEXT NOT NULL,
                        `type` TEXT NOT NULL
                    )
                    """.trimIndent()
                )
            }
        }

        val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `sms_raw` ADD COLUMN `contentHash` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `sms_raw` ADD COLUMN `simSlot` INTEGER NOT NULL DEFAULT -1")
                db.execSQL("ALTER TABLE `sms_raw` ADD COLUMN `source` TEXT NOT NULL DEFAULT 'LIVE'")
                db.execSQL("ALTER TABLE `sms_raw` ADD COLUMN `dropReason` TEXT")
                db.execSQL("ALTER TABLE `sms_raw` ADD COLUMN `retryCount` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `sms_raw` ADD COLUMN `lastError` TEXT")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_sms_raw_contentHash` ON `sms_raw` (`contentHash`)")

                db.execSQL("ALTER TABLE `parse_templates` ADD COLUMN `version` INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE `parse_templates` ADD COLUMN `isEnabled` INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE `parse_templates` ADD COLUMN `hitCount` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `parse_templates` ADD COLUMN `missCount` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `parse_templates` ADD COLUMN `lastMatchedAt` INTEGER")
                db.execSQL("ALTER TABLE `parse_templates` ADD COLUMN `templateKey` TEXT")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_parse_templates_templateKey` ON `parse_templates` (`templateKey`)")

                db.execSQL("ALTER TABLE `merchant_memory` ADD COLUMN `preferredAccountId` INTEGER")
                db.execSQL("ALTER TABLE `merchant_memory` ADD COLUMN `personId` INTEGER")
                db.execSQL("ALTER TABLE `merchant_memory` ADD COLUMN `hitCount` INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE `merchant_memory` ADD COLUMN `source` TEXT NOT NULL DEFAULT 'USER'")
                db.execSQL("ALTER TABLE `merchant_memory` ADD COLUMN `updatedAt` INTEGER NOT NULL DEFAULT 0")

                db.execSQL("ALTER TABLE `reward_accounts` ADD COLUMN `blueprintId` TEXT")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `sms_edit_rules` (
                        `id` TEXT PRIMARY KEY NOT NULL,
                        `kind` TEXT NOT NULL,
                        `signature` TEXT NOT NULL,
                        `targetCommandType` TEXT NOT NULL,
                        `preferredPayee` TEXT,
                        `preferredCategoryName` TEXT,
                        `preferredAccountId` INTEGER,
                        `preferredAccountName` TEXT,
                        `preferredToAccountId` INTEGER,
                        `preferredToAccountName` TEXT,
                        `preferredPersonName` TEXT,
                        `preferredNote` TEXT,
                        `sourceAccountLast4` TEXT,
                        `sampleSnippet` TEXT,
                        `hitCount` INTEGER NOT NULL,
                        `updatedAtMillis` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_sms_edit_rules_kind` ON `sms_edit_rules` (`kind`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_sms_edit_rules_signature` ON `sms_edit_rules` (`signature`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_sms_edit_rules_updatedAtMillis` ON `sms_edit_rules` (`updatedAtMillis`)")
            }
        }

        val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `buy_items` ADD COLUMN `estimatedPricePaise` INTEGER")
                db.execSQL("ALTER TABLE `buy_items` ADD COLUMN `impulseWaitUntilMillis` INTEGER")
                db.execSQL("ALTER TABLE `buy_items` ADD COLUMN `linkedOfferId` INTEGER")
                db.execSQL("ALTER TABLE `transactions` ADD COLUMN `refundedPaise` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `transactions` ADD COLUMN `linkedBuyId` INTEGER")
                db.execSQL("ALTER TABLE `transactions` ADD COLUMN `voucherSavedPaise` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `reward_offers` ADD COLUMN `createdAtEpochDay` INTEGER")
            }
        }

        @Volatile
        private var INSTANCE: XTrackDatabase? = null

        fun getInstance(context: Context): XTrackDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    XTrackDatabase::class.java,
                    DB_NAME
                )
                    .setJournalMode(JournalMode.WRITE_AHEAD_LOGGING)
                    .addMigrations(
                        MIGRATION_1_2,
                        MIGRATION_2_3,
                        MIGRATION_3_4,
                        MIGRATION_4_5,
                        MIGRATION_5_6,
                        MIGRATION_6_7,
                        MIGRATION_7_8,
                        MIGRATION_8_9
                    )
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
