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
        RewardRedemptionEntity::class
    ],
    version = 6,
    exportSchema = false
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
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
